# Synapse (Android)

App para acompanhar pelo celular o robô Synapse que roda no PC: as duas estratégias, saldo e patrimônio, operações
ativas (resultado e custo ao vivo), histórico e avisos. Avisa por notificação quando o robô abre ou fecha uma operação.

## Como funciona
O robô no PC entra com a conta do dono e envia um resumo para a nuvem (Firebase) a cada poucos segundos. O app entra
com a mesma conta e lê esse resumo. Cada conta só enxerga os próprios dados (regras do Firestore). O PC não fica aberto
para a internet: ele só envia.

## Instalar (só na primeira vez)
1. Em **Releases** (lado direito desta página), baixe o **Synapse.apk** da versão mais nova.
2. Abra o arquivo no celular e permita "instalar apps desconhecidos".
3. Entre com o mesmo e-mail e senha configurados no robô do PC (aba Conta → 📱 Celular — app Synapse).

## Atualizações automáticas
A cada mudança enviada para este repositório, o GitHub Actions gera o APK assinado e publica uma **Release** nova.
O app confere sozinho (ao abrir e a cada ~12h), avisa e instala com a confirmação **Atualizar**.

**Assinatura:** todas as versões são assinadas com `app/release.p12`. A senha fica só no segredo `SIGNING_PASSWORD`
do repositório (Settings › Secrets and variables › Actions). Guarde essa senha: sem ela não dá para publicar versões
que atualizem o app instalado.

## Notificações
Sem servidor de push, o Android deixa conferir em segundo plano no máximo a cada ~15 minutos; com o app aberto
atualiza a cada 10 segundos. Aviso instantâneo exige o plano Blaze do Firebase (Cloud Functions + FCM).
