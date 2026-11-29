#!/usr/bin/env python3
"""
Monta repo/ (repositório Maven dentro do projeto) com o JADE 4.6.0, que não está no Maven Central:
  4.6.0                original (revisão SVN 6869)
  4.6.0-pos-java25     com o patch que tira ThreadGroup.destroy() e o catch de ThreadDeath

Uso: python3 testes/montar_repo_jade.py <pasta riscos/jade>
"""
import shutil
import sys
import zipfile
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
ORIGEM = Path(sys.argv[1])
ORIGINAL = ORIGEM / "jade-4.6.0-original"
PATCH = ORIGEM / "patch-pos-java25"
BASE = RAIZ / "repo" / "com" / "tilab" / "jade" / "jade"

POM = """<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.tilab.jade</groupId>
  <artifactId>jade</artifactId>
  <version>{versao}</version>
  <name>JADE</name>
  <description>{descricao}</description>
  <licenses>
    <license>
      <name>GNU Lesser General Public License 2.1</name>
      <url>https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html</url>
    </license>
  </licenses>
</project>
"""

VERSOES = {
    "4.6.0": (ORIGINAL / "lib" / "jade.jar", {},
              "JADE 4.6.0 original (revisão SVN 6869, Telecom Italia)."),
    "4.6.0-pos-java25": (PATCH / "jade-4.6.0-pos-java25.jar",
                         {str(p.relative_to(PATCH / "src")): p for p in (PATCH / "src").rglob("*.java")},
                         "JADE 4.6.0 (revisão SVN 6869) sem ThreadGroup.destroy() e sem catch de ThreadDeath."),
}


def montar_fontes(destino, substituidos):
    fontes = ORIGINAL / "src"
    with zipfile.ZipFile(destino, "w", zipfile.ZIP_DEFLATED) as zf:
        for arquivo in sorted(p for p in fontes.rglob("*") if p.is_file()):
            nome = str(arquivo.relative_to(fontes))
            # data fixa: o mesmo conteúdo gera sempre o mesmo arquivo
            info = zipfile.ZipInfo(nome, date_time=(2022, 12, 2, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            zf.writestr(info, substituidos.get(nome, arquivo).read_bytes())


for versao, (jar, substituidos, descricao) in VERSOES.items():
    pasta = BASE / versao
    pasta.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(jar, pasta / f"jade-{versao}.jar")
    montar_fontes(pasta / f"jade-{versao}-sources.jar", substituidos)
    (pasta / f"jade-{versao}.pom").write_text(POM.format(versao=versao, descricao=descricao), encoding="utf-8")
    print(f"{versao}: {len(substituidos)} fonte(s) substituído(s)")

shutil.copyfile(ORIGINAL / "License", RAIZ / "repo" / "LICENSE-JADE.txt")
shutil.copyfile(PATCH / "jade-4.6.0-pos-java25.patch", RAIZ / "repo" / "jade-4.6.0-pos-java25.patch")
