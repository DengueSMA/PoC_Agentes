#!/usr/bin/env python3
"""
Configura o IntelliJ (Linux) para este projeto, sem passos manuais:
  1. JDK 25 em ~/.jdks (baixa o Eclipse Temurin se não houver);
  2. cadastra no IntelliJ o SDK chamado "25";
  3. se o projeto já foi aberto antes, deixa SDK "25" e language level 25 (.idea/misc.xml).

Uso (com o IntelliJ FECHADO, senão ele sobrescreve a configuração ao sair):
    python3 testes/configurar_intellij.py [pasta-do-projeto] [--abrir]

Os arquivos alterados ganham uma cópia .bak ao lado.
O aceite dos termos da especificação beta, se o IntelliJ pedir, continua sendo um clique seu.
O JADE não precisa de configuração: vem pelo pom.xml.
Variáveis opcionais: IDEA_CONFIG (pasta de configuração do IntelliJ).
"""

import glob
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

NOME_SDK = "25"
CASA = Path.home()
# A API da Adoptium devolve o link do JDK e o SHA-256 oficial; o download só é usado se o hash conferir.
URL_JDK = ("https://api.adoptium.net/v3/assets/latest/25/hotspot"
           "?architecture=x64&image_type=jdk&os=linux&vendor=eclipse")


def falhar(mensagem):
    sys.exit(f"ERRO: {mensagem}")


def intellij_aberto():
    saida = subprocess.run(["pgrep", "-af", r"com\.intellij\.idea\.Main|idea-I[CU]-[0-9.]+/(bin|jbr)/"],
                           capture_output=True, text=True).stdout
    return any(str(os.getpid()) != linha.split()[0] for linha in saida.splitlines())


def achar_jdk():
    candidatos = sorted(glob.glob(str(CASA / ".jdks" / "*25*")))
    for pasta in reversed(candidatos):
        if (Path(pasta) / "bin" / "javac").exists():
            return Path(pasta)
    print("JDK 25 não encontrado em ~/.jdks; baixando o Eclipse Temurin (~200 MB)...")
    destino = CASA / ".jdks"
    destino.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=destino) as tmp:
        arquivo = Path(tmp) / "jdk25.tar.gz"
        baixar_conferido(arquivo)
        with tarfile.open(arquivo) as pacote:
            pacote.extractall(tmp, filter="data")
        extraido = next(p for p in Path(tmp).iterdir() if p.is_dir() and (p / "bin" / "javac").exists())
        final = destino / ("temurin-" + extraido.name.removeprefix("jdk-").split("+")[0])
        extraido.rename(final)
    return final


def abrir_url(url, timeout):
    # A API da Adoptium recusa (403) o identificador padrão do urllib; manda um nome de cliente genérico.
    pedido = urllib.request.Request(url, headers={"User-Agent": "configurar-intellij/1.0"})
    return urllib.request.urlopen(pedido, timeout=timeout)


def pacote_oficial():
    """Link e SHA-256 do JDK 25 mais recente, segundo a API da Adoptium."""
    with abrir_url(URL_JDK, timeout=60) as resposta:
        pacote = json.load(resposta)[0]["binary"]["package"]
    return pacote["link"], pacote["checksum"].lower()


def baixar_conferido(arquivo):
    """Baixa o JDK e confere o SHA-256 antes de qualquer extração, para não instalar um arquivo adulterado."""
    link, esperado = pacote_oficial()
    soma = hashlib.sha256()
    with abrir_url(link, timeout=600) as resposta, open(arquivo, "wb") as saida:
        while bloco := resposta.read(1 << 20):
            soma.update(bloco)
            saida.write(bloco)
    if soma.hexdigest() != esperado:
        falhar(f"o SHA-256 do JDK baixado não confere com o publicado pela Adoptium ({esperado}); nada foi instalado.")
    print(f"JDK conferido: SHA-256 {esperado}")


def achar_config():
    if os.environ.get("IDEA_CONFIG"):
        return Path(os.environ["IDEA_CONFIG"])
    pastas = sorted(glob.glob(str(CASA / ".config" / "JetBrains" / "IdeaI[CU]*" / "options")))
    if not pastas:
        falhar("não achei a configuração do IntelliJ. Abra-o uma vez, feche e rode de novo.")
    return Path(pastas[-1])


def ler_xml(caminho, componente):
    if caminho.exists():
        shutil.copy2(caminho, caminho.with_name(caminho.name + ".bak"))
        arvore = ET.parse(caminho)
    else:
        arvore = ET.ElementTree(ET.Element("application"))
    raiz = arvore.getroot()
    no = raiz.find(f"component[@name='{componente}']")
    if no is None:
        no = ET.SubElement(raiz, "component", name=componente)
    return arvore, no


def gravar(arvore, caminho):
    ET.indent(arvore, space="  ")
    arvore.write(caminho, encoding="unicode")


def cadastrar_sdk(config, jdk):
    java = jdk / "bin" / "java"
    modulos = [linha.split("@")[0] for linha in
               subprocess.run([java, "--list-modules"], capture_output=True, text=True, check=True).stdout.split()]
    versao = re.search(r'"([\d.]+)', subprocess.run([java, "-version"], capture_output=True, text=True,
                                                    check=True).stderr).group(1)

    caminho = config / "jdk.table.xml"
    arvore, tabela = ler_xml(caminho, "ProjectJdkTable")
    for antigo in tabela.findall("jdk"):
        nome = antigo.find("name").get("value")
        casa = antigo.find("homePath").get("value").replace("$USER_HOME$", str(CASA))
        if nome == NOME_SDK or Path(casa) == jdk:
            tabela.remove(antigo)

    sdk = ET.SubElement(tabela, "jdk", version="2")
    ET.SubElement(sdk, "name", value=NOME_SDK)
    ET.SubElement(sdk, "type", value="JavaSDK")
    ET.SubElement(sdk, "version", value=f'java version "{versao}"')
    ET.SubElement(sdk, "homePath", value=str(jdk))
    raizes = ET.SubElement(sdk, "roots")

    def grupo(nome, urls):
        composto = ET.SubElement(ET.SubElement(raizes, nome), "root", type="composite")
        for url in urls:
            ET.SubElement(composto, "root", url=url, type="simple")

    grupo("annotationsPath", ["jar://$APPLICATION_HOME_DIR$/plugins/java/lib/resources/jdkAnnotations.jar!/"])
    grupo("classPath", [f"jrt://{jdk}!/{m}" for m in modulos])
    grupo("javadocPath", [])
    fontes = jdk / "lib" / "src.zip"
    grupo("sourcePath", [f"jar://{fontes}!/{m}" for m in modulos] if fontes.exists() else [])
    ET.SubElement(sdk, "additional")
    gravar(arvore, caminho)
    print(f'SDK "{NOME_SDK}" cadastrado: {jdk} ({len(modulos)} módulos)')


def fixar_projeto(projeto):
    if not (projeto / "pom.xml").exists():
        falhar(f"{projeto} não tem pom.xml: informe a pasta do projeto.")
    caminho = projeto / ".idea" / "misc.xml"
    if not caminho.exists():
        # Clone novo, nunca aberto: o IntelliJ cria a .idea ao importar o pom.xml. Não criar a .idea
        # aqui, senão ele a trata como projeto já existente e não importa o Maven.
        print(f"Projeto {projeto}: o IntelliJ configura pelo pom.xml (Java 25) ao abrir")
        return
    texto = caminho.read_text(encoding="utf-8")
    novo = re.sub(r'languageLevel="[^"]*"', 'languageLevel="JDK_25"', texto)
    novo = re.sub(r'project-jdk-name="[^"]*"', f'project-jdk-name="{NOME_SDK}"', novo)
    if novo != texto:
        caminho.write_text(novo, encoding="utf-8")
    print(f"Projeto {projeto}: SDK {NOME_SDK}, language level 25")


def abrir(projeto):
    lancadores = sorted(glob.glob(str(CASA / "idea-I[CU]-*" / "bin" / "idea")))
    lancador = lancadores[-1] if lancadores else shutil.which("idea")
    if not lancador:
        print("Não achei o lançador do IntelliJ; abra a pasta do projeto manualmente.")
        return
    subprocess.Popen([lancador, str(projeto)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                     stdin=subprocess.DEVNULL, start_new_session=True)
    print("IntelliJ abrindo...")


def main():
    argumentos = [a for a in sys.argv[1:] if a != "--abrir"]
    projeto = Path(argumentos[0] if argumentos else Path(__file__).parent.parent).resolve()
    if intellij_aberto() and not os.environ.get("IDEA_CONFIG"):
        falhar("o IntelliJ está aberto. Feche-o (File > Exit) e rode de novo.")
    config = achar_config()
    cadastrar_sdk(config, achar_jdk())
    fixar_projeto(projeto)
    if "--abrir" in sys.argv:
        abrir(projeto)
    print("Pronto.")


if __name__ == "__main__":
    main()
