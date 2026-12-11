package com.synapse.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * Conversa com a nuvem (Firebase) sem SDK: login por e-mail/senha e leitura do resumo que o robô do PC envia.
 * O robô grava em usuarios/{uid}/estado/atual um campo "json" com tudo (saldo, operações, histórico, avisos).
 * As regras do Firestore só deixam cada conta ler os próprios dados.
 */
public final class Api {
    private Api() {}

    public static final String KEY = "AIzaSyCZT-X-tRxy6g738M4Tviae-0iUAf_FhLw";
    public static final String PROJECT = "synapse-app-aa3b5";
    static final String PREFS = "conta";

    /** Erro com mensagem já em português para mostrar na tela. */
    public static class ApiException extends Exception {
        public final int code;
        public ApiException(String msg, int code) { super(msg); this.code = code; }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean loggedIn(Context c) {
        return prefs(c).getString("refresh", null) != null;
    }

    public static String email(Context c) {
        return prefs(c).getString("email", "");
    }

    public static void logout(Context c) {
        prefs(c).edit().clear().apply();
    }

    /** Entra com e-mail e senha. A senha não fica guardada: só o "refresh token" do Firebase. */
    public static void login(Context c, String email, String senha) throws ApiException {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email.trim());
            body.put("password", senha);
            body.put("returnSecureToken", true);
        } catch (Exception ignored) {
        }
        JSONObject r = post("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + KEY,
                body.toString(), "application/json");
        prefs(c).edit()
                .putString("email", email.trim())
                .putString("uid", r.optString("localId"))
                .putString("refresh", r.optString("refreshToken"))
                .putString("id", r.optString("idToken"))
                .putLong("id_ate", System.currentTimeMillis() + (r.optLong("expiresIn", 3600) - 120) * 1000L)
                .apply();
    }

    /** Token de acesso válido (renova sozinho a cada ~1 hora). */
    private static synchronized String token(Context c) throws ApiException {
        SharedPreferences p = prefs(c);
        String id = p.getString("id", null);
        if (id != null && System.currentTimeMillis() < p.getLong("id_ate", 0)) return id;
        String refresh = p.getString("refresh", null);
        if (refresh == null) throw new ApiException("Entre de novo com seu e-mail e senha.", 401);
        String form;
        try {
            form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8");
        } catch (Exception e) {
            throw new ApiException("Erro interno.", 0);
        }
        JSONObject r = post("https://securetoken.googleapis.com/v1/token?key=" + KEY, form,
                "application/x-www-form-urlencoded");
        id = r.optString("id_token");
        p.edit().putString("id", id)
                .putString("refresh", r.optString("refresh_token", refresh))
                .putString("uid", r.optString("user_id", p.getString("uid", "")))
                .putLong("id_ate", System.currentTimeMillis() + (r.optLong("expires_in", 3600) - 120) * 1000L)
                .apply();
        return id;
    }

    /**
     * O último resumo enviado pelo robô, ou null se o robô ainda não enviou nada para esta conta.
     * Rode fora da thread principal.
     */
    public static JSONObject estado(Context c) throws ApiException {
        String uid = prefs(c).getString("uid", "");
        String url = "https://firestore.googleapis.com/v1/projects/" + PROJECT
                + "/databases/(default)/documents/usuarios/" + uid + "/estado/atual";
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(15000);
            con.setReadTimeout(20000);
            con.setRequestProperty("Authorization", "Bearer " + token(c));
            int code = con.getResponseCode();
            if (code == 404) return null;
            if (code == 401 || code == 403) {
                prefs(c).edit().remove("id").apply();
                throw new ApiException("Sem permissão para ler os dados (confira as regras do Firestore).", code);
            }
            if (code != 200) throw new ApiException("A nuvem respondeu com erro " + code + ".", code);
            JSONObject doc = new JSONObject(readAll(con.getInputStream()));
            JSONObject f = doc.optJSONObject("fields");
            if (f == null || f.optJSONObject("json") == null) return null;
            return new JSONObject(f.getJSONObject("json").optString("stringValue", "{}"));
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException("Sem conexão com a internet.", 0);
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /**
     * Manda um pedido ao robô (pausar, ligar, encerrar, encerrar_mercado). Devolve o nome do documento criado, para
     * acompanhar o resultado com {@link #statusComando}. extras: pares chave/valor (ex.: "op_id", "123").
     */
    public static String comando(Context c, String acao, String... extras) throws ApiException {
        String uid = prefs(c).getString("uid", "");
        try {
            JSONObject fields = new JSONObject();
            fields.put("acao", new JSONObject().put("stringValue", acao));
            fields.put("status", new JSONObject().put("stringValue", "pendente"));
            fields.put("criado_ts", new JSONObject().put("integerValue", String.valueOf(System.currentTimeMillis() / 1000)));
            for (int i = 0; i + 1 < extras.length; i += 2) {
                fields.put(extras[i], new JSONObject().put("stringValue", extras[i + 1]));
            }
            String url = "https://firestore.googleapis.com/v1/projects/" + PROJECT
                    + "/databases/(default)/documents/usuarios/" + uid + "/comandos";
            JSONObject r = request("POST", url, new JSONObject().put("fields", fields).toString(), token(c));
            return r.optString("name");
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException("Não deu para enviar o pedido.", 0);
        }
    }

    /** {status, mensagem} de um pedido; status "pendente", "feito" ou "erro". */
    public static String[] statusComando(Context c, String nome) throws ApiException {
        try {
            JSONObject r = request("GET", "https://firestore.googleapis.com/v1/" + nome, null, token(c));
            JSONObject f = r.optJSONObject("fields");
            if (f == null) return new String[]{"pendente", ""};
            String st = f.optJSONObject("status") != null ? f.getJSONObject("status").optString("stringValue", "pendente") : "pendente";
            String msg = f.optJSONObject("mensagem") != null ? f.getJSONObject("mensagem").optString("stringValue", "") : "";
            return new String[]{st, msg};
        } catch (ApiException e) {
            if (e.code == 404) return new String[]{"feito", ""};
            throw e;
        } catch (Exception e) {
            throw new ApiException("Sem conexão com a internet.", 0);
        }
    }

    private static JSONObject request(String metodo, String url, String body, String token) throws ApiException {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(15000);
            con.setReadTimeout(20000);
            con.setRequestMethod(metodo);
            con.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                con.setDoOutput(true);
                con.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = con.getOutputStream()) {
                    o.write(body.getBytes("UTF-8"));
                }
            }
            int code = con.getResponseCode();
            String txt = readAll(code < 400 ? con.getInputStream() : con.getErrorStream());
            if (code == 403) throw new ApiException("Sem permissão (confira as regras do Firestore).", code);
            if (code >= 400) throw new ApiException("A nuvem respondeu com erro " + code + ".", code);
            return new JSONObject(txt.isEmpty() ? "{}" : txt);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException("Sem conexão com a internet.", 0);
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static JSONObject post(String url, String body, String type) throws ApiException {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(15000);
            con.setReadTimeout(20000);
            con.setRequestMethod("POST");
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", type);
            try (OutputStream o = con.getOutputStream()) {
                o.write(body.getBytes("UTF-8"));
            }
            int code = con.getResponseCode();
            String txt = readAll(code < 400 ? con.getInputStream() : con.getErrorStream());
            JSONObject r = new JSONObject(txt.isEmpty() ? "{}" : txt);
            if (code >= 400) {
                String m = r.optJSONObject("error") != null ? r.getJSONObject("error").optString("message") : "";
                throw new ApiException(traduzir(m), code);
            }
            return r;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException("Sem conexão com a internet.", 0);
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static String traduzir(String m) {
        if (m == null) m = "";
        if (m.contains("INVALID_LOGIN_CREDENTIALS") || m.contains("INVALID_PASSWORD") || m.contains("EMAIL_NOT_FOUND"))
            return "E-mail ou senha incorretos.";
        if (m.contains("INVALID_EMAIL")) return "E-mail inválido.";
        if (m.contains("USER_DISABLED")) return "Esta conta foi desativada.";
        if (m.contains("TOO_MANY_ATTEMPTS")) return "Muitas tentativas. Espere alguns minutos e tente de novo.";
        if (m.contains("TOKEN_EXPIRED") || m.contains("INVALID_REFRESH_TOKEN") || m.contains("USER_NOT_FOUND"))
            return "Sua sessão expirou. Entre de novo.";
        if (m.contains("API key") || m.contains("API_KEY")) return "Chave do projeto inválida (avise o suporte).";
        if (m.contains("OPERATION_NOT_ALLOWED") || m.contains("PASSWORD_LOGIN_DISABLED"))
            return "Login por e-mail e senha não está ativado no Firebase.";
        return "Não deu para entrar (" + m + ").";
    }

    static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream is = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = is.read(b)) > 0) bo.write(b, 0, n);
            return bo.toString("UTF-8");
        }
    }
}
