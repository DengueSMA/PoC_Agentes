#!/usr/bin/env bash
# Roda todos os testes do simulador e diz PASSOU/FALHOU em cada um. Uso: ./testes/testar.sh
# Variáveis opcionais: JDK (pasta do JDK), JADE_VERSION (4.6.0-pos-java25 ou 4.6.0),
# POC_MODELOS (pasta do DOC_DengueSMA, com o autômato de referência; padrão: clonado ao lado deste repositório).
RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
JDK="${JDK:-$HOME/.jdks/temurin-25.0.5.1}"
POC_MODELOS="${POC_MODELOS:-$(dirname "$RAIZ")/DOC_DengueSMA}"
R="$RAIZ/testes/resultados"
falhas=0

ok()    { echo "  PASSOU  $1"; }
falha() { echo "  FALHOU  $1  (ver $2)"; falhas=$((falhas + 1)); }

if (exec 3<>/dev/tcp/127.0.0.1/1099) 2>/dev/null; then
    echo "A porta 1099 do JADE está em uso: feche a simulação que estiver aberta (janela ou IntelliJ) e rode de novo."
    exit 1
fi
echo "Java: $("$JDK/bin/java" -version 2>&1 | head -1)"
rm -rf "$R"; mkdir -p "$R/classes"
# Compila o projeto pelo Maven Wrapper e pega o classpath das dependências.
(cd "$RAIZ" && JAVA_HOME="$JDK" ./mvnw -B -q ${JADE_VERSION:+-Djade.version=$JADE_VERSION} clean compile \
    dependency:build-classpath -Dmdep.outputFile="$R/classpath.txt") > "$R/maven.log" 2>&1 \
    || { echo "FALHOU o Maven (ver $R/maven.log)"; exit 1; }
DEPS="$(cat "$R/classpath.txt")"
echo "JADE: $(tr ':' '\n' < "$R/classpath.txt" | grep '/jade-' | sed 's#.*/##')"
"$JDK/bin/javac" -encoding UTF-8 -d "$R/classes" -cp "$RAIZ/target/classes:$DEPS" "$RAIZ"/testes/sir/*.java \
    > "$R/javac.log" 2>&1 || { echo "FALHOU a compilação dos testes (ver $R/javac.log)"; exit 1; }
CP="$R/classes:$RAIZ/target/classes:$DEPS"

# Compara saida/ da pasta $1 com o autômato de referência; devolve 0 se OK.
automato() {
    mkdir -p "$1/scripts"
    cp "$RAIZ/testes/comparar_com_automato.py" "$1/scripts/"
    MPLBACKEND=Agg python3 "$1/scripts/comparar_com_automato.py" "$POC_MODELOS" > "$1/automato.txt" 2>&1
}

# Log da execução mais recente gravada em resultados/<nome>/saida (ver saida/ultima.txt).
log_de() { echo "$R/$1/saida/$(cat "$R/$1/saida/ultima.txt" 2>/dev/null)/execucao.log"; }

# executa <nome> <classe e argumentos...> dentro de resultados/<nome>
executa() {
    local nome="$1"; shift
    mkdir -p "$R/$nome"
    (cd "$R/$nome" && timeout 200 "$JDK/bin/java" -cp "$CP" "$@" > saida.txt 2>&1)
}

echo "1. Execução normal (50x50, 35 passos)"
executa normal sir.Main lado=50 passos=35 intervalo=0 janela=false
if [ $? -eq 0 ] && grep -q "Execução recuperada: não" "$(log_de normal)"; then
    ok "conclui sem recuperações"; else falha "conclui sem recuperações" "$R/normal"; fi
if automato "$R/normal"; then ok "igual ao autômato: $(tail -1 "$R/normal/automato.txt")"
else falha "comparação com o autômato" "$R/normal/automato.txt"; fi

echo "2. Recomeçar (no meio, depois de concluída, de novo)"
executa recomecar sir.TesteRecomecar
if [ "$(grep -c '^TESTE' "$R/recomecar/saida.txt")" = 3 ]; then ok "3 cenários"; else falha "Recomeçar" "$R/recomecar"; fi
# Início + 2 Recomeçar = 3 execuções, cada uma na sua pasta, com início e fim no próprio log.
pastas=$(find "$R/recomecar/saida" -mindepth 1 -maxdepth 1 -type d | wc -l)
completas=$(grep -l "Início" "$R"/recomecar/saida/*/execucao.log 2>/dev/null | xargs -r grep -l "concluída\|Recomeçar: esta execução termina" | wc -l)
if [ "$pastas" = 3 ] && [ "$completas" = 3 ]; then ok "uma pasta por execução (3 pastas, cada uma com o seu log)"
else falha "uma pasta por execução ($pastas pastas, $completas logs completos)" "$R/recomecar/saida"; fi

echo "3. Fechar o programa no meio de um passo (5 sementes)"
for s in 1 2 3 5 8; do
    executa "fechar-$s" sir.Estresse 0 "$s" 0
    if [ $? -eq 0 ] && ! grep -qE "Uncaught Exception|Recuperação" "$R/fechar-$s/saida.txt"; then
        ok "semente $s: sem crash e sem recuperação falsa"; else falha "semente $s" "$R/fechar-$s"; fi
done

echo "4. Falhas de células (devem se recuperar e bater com o autômato)"
for modo in morte1 morte3 travada persistente; do
    executa "$modo" sir.TesteRecuperacao "$modo"
    if grep -q "concluiu = true" "$R/$modo/saida.txt" && automato "$R/$modo"; then
        ok "$modo: $(grep -o 'Execução recuperada: sim, [0-9]*' "$(log_de "$modo")") recuperação(ões)"
    elif grep -q "bloqueou o registro\|não foi possível recriar" "$(log_de "$modo")" 2>/dev/null; then
        echo "  ATENÇÃO $modo: caiu no defeito conhecido do JADE (pausou com ERRO, não congelou). Rode de novo."
    else falha "$modo" "$R/$modo"; fi
done

echo "5. Segurança"
# A plataforma JADE só pode escutar em 127.0.0.1, nunca em todas as interfaces de rede.
mkdir -p "$R/rede"
(cd "$R/rede" && timeout 120 "$JDK/bin/java" -cp "$CP" sir.Main lado=10 passos=100 intervalo=100 janela=false \
    > saida.txt 2>&1) &
for _ in $(seq 1 60); do ss -ltn | grep -q ':1099 ' && break; sleep 0.5; done
escuta=$(ss -ltn | awk '$4 ~ /:1099$/ {print $4}' | sort -u | tr '\n' ' ')
# Prova prática: conectar pelo IP da rede local desta máquina (não o loopback) tem de ser recusado.
ip_rede=$(hostname -I 2>/dev/null | awk '{print $1}')
de_fora="sem IP de rede para testar"
if [ -n "$ip_rede" ]; then
    if timeout 3 bash -c "exec 3<>/dev/tcp/$ip_rede/1099" 2>/dev/null; then de_fora="ACEITA"; else de_fora="recusada"; fi
fi
wait
case "$escuta" in
    "127.0.0.1:1099 "|"[::ffff:127.0.0.1]:1099 ")
        if [ "$de_fora" != "ACEITA" ]; then ok "rede: porta 1099 só no loopback ($escuta); conexão por $ip_rede $de_fora"
        else falha "rede: conexão por $ip_rede aceita" "$R/rede"; fi ;;
    *) falha "rede: porta 1099 escutando em '$escuta'" "$R/rede" ;;
esac
# Mensagens malformadas de um intruso são descartadas e a simulação conclui igual ao autômato.
executa intruso sir.TesteMensagemInvalida
descartadas=$(grep -c "mensagem descartada" "$R/intruso/saida.txt")
if grep -q "concluiu = true" "$R/intruso/saida.txt" && [ "$descartadas" -eq 4 ] && automato "$R/intruso"; then
    ok "mensagens: 4 malformadas descartadas, simulação igual ao autômato"
else falha "mensagens: malformadas ($descartadas descartadas)" "$R/intruso"; fi
# Parâmetro inválido encerra na hora com erro claro, em vez de deixar o processo pendurado.
mkdir -p "$R/parametros"
(cd "$R/parametros" && timeout 30 "$JDK/bin/java" -cp "$CP" sir.Main lado=-3 janela=false > saida.txt 2>&1)
codigo=$?
if [ "$codigo" -eq 2 ] && grep -q "Parâmetro inválido: lado deve estar entre 1" "$R/parametros/saida.txt"; then
    ok "parâmetros: lado=-3 recusado na hora, com mensagem clara"
else falha "parâmetros: lado=-3 (código de saída $codigo)" "$R/parametros"; fi

echo
if [ $falhas -eq 0 ]; then echo "TUDO PASSOU. Resultados e logs em testes/resultados/"; else echo "$falhas teste(s) falharam."; fi
exit $falhas
