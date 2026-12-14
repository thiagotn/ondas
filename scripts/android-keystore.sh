#!/usr/bin/env bash
# Cria a chave de assinatura do app Android e a entrega ao GitHub Actions.
#
# Rode VOCÊ, no seu terminal (não por um assistente): as senhas são pedidas na hora, sem eco, e
# não ficam em arquivo, em histórico de shell nem em conversa nenhuma. O script não imprime segredo.
#
#   bash scripts/android-keystore.sh
#
# O que ele faz:
#   1. cria o keystore em ~/.ondas/ondas-release.jks, se ainda não existir (fora do repositório);
#   2. grava quatro segredos no repositório do GitHub, para o workflow `Android` assinar o APK:
#      ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, ANDROID_KEY_PASSWORD;
#   3. mostra a impressão digital SHA-256 do certificado (é pública; serve para App Links).
#
# GUARDE UMA CÓPIA do keystore e da senha fora deste computador. O Android só aceita atualizar um
# app com a MESMA chave: perdê-la obriga todo mundo a desinstalar e instalar de novo.
set -euo pipefail

KEYSTORE="${ONDAS_KEYSTORE:-$HOME/.ondas/ondas-release.jks}"
ALIAS="${ONDAS_KEY_ALIAS:-ondas}"

command -v keytool >/dev/null || { echo "keytool não encontrado (vem com o JDK)"; exit 1; }
command -v gh >/dev/null || { echo "gh não encontrado (https://cli.github.com)"; exit 1; }
[ -t 0 ] || { echo "rode num terminal de verdade: as senhas são digitadas na hora"; exit 1; }

read -rsp "senha do keystore (6+ caracteres): " SENHA; echo
[ "${#SENHA}" -ge 6 ] || { echo "senha curta demais"; exit 1; }
# Exportada para o keytool lê-la do ambiente (`-storepass:env`): assim ela não aparece na linha de comando.
export SENHA

if [ -f "$KEYSTORE" ]; then
  echo "usando o keystore que já existe: $KEYSTORE"
  keytool -list -keystore "$KEYSTORE" -storepass:env SENHA -alias "$ALIAS" >/dev/null 2>&1 \
    || { echo "senha errada, ou o alias \"$ALIAS\" não existe nesse keystore"; exit 1; }
else
  read -rsp "repita a senha: " DE_NOVO; echo
  [ "$SENHA" = "$DE_NOVO" ] || { echo "as senhas não são iguais"; exit 1; }
  mkdir -p "$(dirname "$KEYSTORE")"
  chmod 700 "$(dirname "$KEYSTORE")"
  # PKCS12 usa uma senha só para o arquivo e para a chave.
  keytool -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -alias "$ALIAS" \
    -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=ondas" \
    -storepass:env SENHA -keypass:env SENHA >/dev/null
  chmod 600 "$KEYSTORE"
  echo "keystore criado: $KEYSTORE"
fi

echo "gravando os segredos no GitHub…"
base64 -w0 "$KEYSTORE" | gh secret set ANDROID_KEYSTORE_BASE64
printf '%s' "$SENHA" | gh secret set ANDROID_KEYSTORE_PASSWORD
printf '%s' "$SENHA" | gh secret set ANDROID_KEY_PASSWORD
printf '%s' "$ALIAS" | gh secret set ANDROID_KEY_ALIAS

echo
echo "impressão digital do certificado (pública):"
keytool -list -v -keystore "$KEYSTORE" -storepass:env SENHA -alias "$ALIAS" 2>/dev/null | sed -n 's/^[[:space:]]*SHA256: /  /p'
echo
echo "pronto. Para assinar um APK nesta máquina, exporte no SEU terminal, sem colar a senha em lugar nenhum:"
echo "  export ONDAS_KEYSTORE=\"$KEYSTORE\" ONDAS_KEY_ALIAS=\"$ALIAS\""
echo "  read -rs ONDAS_KEYSTORE_PASSWORD && export ONDAS_KEYSTORE_PASSWORD ONDAS_KEY_PASSWORD=\"\$ONDAS_KEYSTORE_PASSWORD\""
echo "  (cd android && ./gradlew assembleRelease)"
echo
echo "faça agora uma cópia de $KEYSTORE e da senha num lugar seguro."
