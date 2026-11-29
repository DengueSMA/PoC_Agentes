# POC-ambiente-geo

Simulador SIR celular (um agente JADE por célula da grade), com recuperação automática de células que falham.

## Requisitos

- **JDK 25** (LTS). É a única instalação manual. O Maven, o JADE e as demais dependências vêm pelo projeto.
- Internet no primeiro uso, para o Maven Wrapper baixar o Maven 3.9.9 e os plugins.

## Rodar

Linux/macOS:

```bash
./mvnw compile exec:java -Dexec.args="lado=50 passos=60 intervalo=150"
```

Windows (PowerShell):

```powershell
.\mvnw.cmd compile exec:java "-Dexec.args=lado=50 passos=60 intervalo=150"
```

Se o Maven reclamar de "release version 25 not supported", o `JAVA_HOME` está apontando para um JDK antigo.

No **IntelliJ**: *File → Open* na pasta do projeto (ele carrega o `pom.xml`), escolha o SDK 25 e rode a
configuração **SimuladorSIR**.

## Parâmetros

| Parâmetro | Padrão | O que é |
| --- | --- | --- |
| `lado` | 50 | lado da grade (lado × lado agentes) |
| `passos` | 60 | passos da simulação |
| `intervalo` | 150 | pausa entre passos, em ms |
| `janela` | true | `false` roda sem interface |
| `limite` | 10000 | ms sem resposta até o coordenador recuperar as células |
| `sniffer` | false | abre o Sniffer do JADE |

## Saída

`saida/serie.csv` (totais por passo, com a coluna `recuperacoes`), `saida/grade_i_tNN.csv` e
`saida/execucao.log` (recuperações e se a execução foi recuperada).

## JADE

O JADE 4.6.0 é a última versão oficial e não está no Maven Central, então os jars ficam em `repo/`:

- `4.6.0-pos-java25` (padrão): o 4.6.0 sem as chamadas que o Java está removendo
  (`ThreadGroup.destroy()` e `ThreadDeath`). O patch está em `repo/jade-4.6.0-pos-java25.patch`.
- `4.6.0`: o original. Para usá-lo: `./mvnw -Djade.version=4.6.0 compile exec:java`.

O JADE é LGPL (`repo/LICENSE-JADE.txt`); os fontes de cada versão estão nos `-sources.jar` de `repo/`.
