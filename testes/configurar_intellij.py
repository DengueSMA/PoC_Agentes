#!/usr/bin/env python3
"""
Configura o IntelliJ (Linux) para este projeto, sem passos manuais:
  1. JDK 25 em ~/.jdks (baixa o Eclipse Temurin se não houver);
  2. cadastra no IntelliJ o SDK chamado "25";
  3. define a variável JADE_HOME usada pela biblioteca JADE do projeto;
  4. deixa o projeto em SDK "25" e language level 25 (.idea/misc.xml).

Uso (com o IntelliJ FECHADO, senão ele sobrescreve a configuração ao sair):
    python3 testes/configurar_intellij.py [pasta-do-projeto] [--abrir]

Os arquivos alterados ganham uma cópia .bak ao lado.
O aceite dos termos da especificação beta, se o IntelliJ pedir, continua sendo um clique seu.
Variáveis opcionais: IDEA_CONFIG (pasta de configuração do IntelliJ), JADE_HOME.
"""

import glob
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
URL_JDK = "https://api.adoptium.net/v3/binary/latest/25/ga/linux/x64/jdk/hotspot/normal/eclipse"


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
        urllib.request.urlretrieve(URL_JDK, arquivo)
        with tarfile.open(arquivo) as pacote:
            pacote.extractall(tmp, filter="data")
        extraido = next(p for p in Path(tmp).iterdir() if p.is_dir() and (p / "bin" / "javac").exists())
        final = destino / ("temurin-" + extraido.name.removeprefix("jdk-").split("+")[0])
        extraido.rename(final)
    return final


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


def definir_jade_home(config):
    jade = Path(os.environ.get("JADE_HOME", CASA / "jade"))
    if not (jade / "lib" / "jade.jar").exists():
        falhar(f"jade.jar não encontrado em {jade}/lib. Defina JADE_HOME com a pasta do JADE.")
    caminho = config / "path.macros.xml"
    arvore, macros = ler_xml(caminho, "PathMacrosImpl")
    for antigo in macros.findall("macro[@name='JADE_HOME']"):
        macros.remove(antigo)
    ET.SubElement(macros, "macro", name="JADE_HOME", value=str(jade))
    gravar(arvore, caminho)
    print(f"JADE_HOME = {jade}")


def fixar_projeto(projeto):
    caminho = projeto / ".idea" / "misc.xml"
    if not caminho.exists():
        falhar(f"{caminho} não existe: informe a pasta do projeto.")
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
    definir_jade_home(config)
    fixar_projeto(projeto)
    if "--abrir" in sys.argv:
        abrir(projeto)
    print("Pronto.")


if __name__ == "__main__":
    main()
