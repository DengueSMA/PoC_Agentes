"""
Compara a saída do simulador com agentes (grade_i_tNN.csv) com o autômato de
referência em laço (POC-modelos/docs/automato_sir.py), célula a célula.

Uso (na raiz de POC-ambiente-geo, depois de rodar o simulador 50x50 por pelo menos 35 passos):
    python scripts/comparar_com_automato.py [caminho/para/POC-modelos] [pasta-da-execucao]

Por padrão procura POC-modelos ao lado de POC-ambiente-geo (pasta Dengue-SMA) e compara a
execução mais recente (a pasta indicada em saida/ultima.txt).
"""

import sys
from pathlib import Path

import numpy as np

RAIZ = Path(__file__).resolve().parent.parent
POC_MODELOS = Path(sys.argv[1]) if len(sys.argv) > 1 else RAIZ.parent / "POC-modelos"
sys.path.insert(0, str(POC_MODELOS / "docs"))
import automato_sir  # noqa: E402

TOLERANCIA = 1e-9


def pasta_da_execucao():
    if len(sys.argv) > 2:
        return Path(sys.argv[2])
    saida = RAIZ / "saida"
    ultima = saida / "ultima.txt"
    return saida / ultima.read_text(encoding="utf-8").strip() if ultima.exists() else saida


def main():
    referencia = automato_sir.simular()  # {t: matriz de i}, parâmetros ajustados do Modelo1
    pasta = pasta_da_execucao()
    print(f"Execução: {pasta}")
    maior_diferenca = 0.0
    comparados = 0
    for t in sorted(referencia):
        arquivo = pasta / f"grade_i_t{t:02d}.csv"
        if not arquivo.exists():  # o simulador grava a grade a cada 5 passos
            continue
        agentes = np.loadtxt(arquivo, delimiter=",")
        diferenca = np.abs(agentes - referencia[t]).max()
        maior_diferenca = max(maior_diferenca, diferenca)
        comparados += 1
        print(f"t = {t:2d}: soma de i = {agentes.sum():10.4f} (referência {referencia[t].sum():10.4f}), "
              f"maior diferença por célula = {diferenca:.2e}")
    if comparados == 0:
        print(f"Nenhuma grade encontrada em {pasta}. Rode antes: sir.Main passos=35 intervalo=0 janela=false")
        return 1
    resultado = "OK" if maior_diferenca <= TOLERANCIA else "DIVERGENTE"
    print(f"\n{resultado}: maior diferença = {maior_diferenca:.2e} (tolerância {TOLERANCIA:.0e})")
    return 0 if resultado == "OK" else 1


if __name__ == "__main__":
    sys.exit(main())
