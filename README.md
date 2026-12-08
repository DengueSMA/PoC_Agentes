# PoC_Agentes

> [!NOTE]
> O conteúdo desta prova de conceito está sendo publicado.

Simulador SIR celular (um agente JADE por célula da grade), com recuperação automática de células que falham. É a
prova de conceito de agentes do TCC **Sistemas Multiagentes e Dengue: Uma Simulação *in silico* Orientada a Dados Abertos**, da organização
[DengueSMA](https://github.com/DengueSMA): mostra que o autômato celular SIR pode ser executado como Sistema
Multiagentes no JADE, com o mesmo resultado do autômato de referência.

![Simulação SIR com 2500 agentes JADE (grade 50 × 50, 60 passos): a infecção parte de uma célula e se espalha em onda](docs/simulacao-sir.gif)

| Repositório | Conteúdo |
|---|---|
| [TCC1](https://github.com/DengueSMA/TCC1) | Texto do TCC em LaTeX |
| [PoC_Dados](https://github.com/DengueSMA/PoC_Dados) | Seleção e tratamento dos dados abertos (SINAN, clima, população) |
| **PoC_Agentes** | Autômato celular SIR com agentes JADE e teste de carga (este) |
| [DOC_DengueSMA](https://github.com/DengueSMA/DOC_DengueSMA) | Estudo dos modelos (inclui o autômato de referência) e documentação do projeto |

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

No **IntelliJ**: *File → Open* na pasta do projeto. Ele importa o `pom.xml` sozinho; se pedir, escolha
um JDK 25 e aceite o aviso do nível de linguagem 25. As configurações **SimuladorSIR**, **TesteFalhas** e
**HelloWorld** vêm em `.run/`. Se os arquivos não aparecerem no painel, use *Reload All Maven Projects*
(`Ctrl+Shift+A`).

## Parâmetros

| Parâmetro | Padrão | O que é |
| --- | --- | --- |
| `lado` | 50 | lado da grade (lado × lado agentes) |
| `passos` | 60 | passos da simulação |
| `intervalo` | 150 | pausa entre passos, em ms |
| `janela` | true | `false` roda sem interface |
| `limite` | 10000 | ms sem resposta até o coordenador recuperar as células |
| `sniffer` | false | abre o Sniffer do JADE |
| `rma` | false | abre o RMA do JADE (para derrubar ou suspender células na mão e testar a recuperação) |

Valores fora do esperado (por exemplo `lado=0` ou `janela=sim`) encerram o programa com uma mensagem de erro.

## Rede

A plataforma JADE escuta na porta 1099 **só em `127.0.0.1`**: outras máquinas da rede não conseguem se conectar
nem mandar mensagens aos agentes. Isso fica em `src/sir/Plataforma.java`. A porta precisa estar livre; se uma
simulação já estiver aberta, feche-a antes de rodar outra.

## Saída

Cada execução vai para uma pasta própria, `saida/AAAA-MM-DD_HH-MM-SS/` (abrir o programa e cada
Recomeçar começam uma execução nova). Dentro dela:

- `serie.csv`: totais por passo, com a coluna `recuperacoes`;
- `grade_i_tNN.csv`: a grade de infectados a cada 5 passos;
- `execucao.log`: parâmetros, recuperações e, no fim, se a execução foi recuperada.

O nome da pasta mais recente fica em `saida/ultima.txt`, e a janela mostra onde a execução está sendo salva.

## Testes

- **`./testes/testar.sh`** roda os testes automatizados e diz PASSOU/FALHOU em cada um: execução normal comparada
  célula a célula com o autômato de referência, Recomeçar, fechar o programa no meio de um passo, falhas de células
  (devem se recuperar e continuar iguais ao autômato) e segurança. A comparação usa `docs/automato_sir.py` do
  [DOC_DengueSMA](https://github.com/DengueSMA/DOC_DengueSMA), clonado ao lado deste repositório (ou na pasta indicada
  em `POC_MODELOS`), e precisa de Python 3 com NumPy. Para comparar só a última execução:
  `python3 testes/comparar_com_automato.py`.
- **`testes/carga/`**: teste de carga do JADE e do protocolo do E3 (quantos agentes cabem, contêineres, pessoas como
  agentes leves e deslocamento diário em Cascavel), com o [relatório](testes/carga/teste-carga-agentes-jade.md) e os
  *benchmarks*. Ficam fora do Maven e são compilados à mão.
- **`testes/sir/Estresse.java`**: manda 80 comandos aleatórios e encerra o programa no meio de um passo.

## Qualidade

O código é analisado pelo SonarQube Cloud a cada *push* e *pull request*, pelo GitHub Actions
(`.github/workflows/sonar.yml`). Os problemas apontados viram itens do *backlog* no quadro Kanban da organização.

## JADE

O JADE 4.6.0 é a última versão oficial e não está no Maven Central, então os jars ficam em `repo/`:

- `4.6.0-pos-java25` (padrão): o 4.6.0 sem as chamadas que o Java está removendo
  (`ThreadGroup.destroy()` e `ThreadDeath`). O patch está em `repo/jade-4.6.0-pos-java25.patch`.
- `4.6.0`: o original. Para usá-lo: `./mvnw -Djade.version=4.6.0 compile exec:java`.

O JADE é LGPL (`repo/LICENSE-JADE.txt`); os fontes de cada versão estão nos `-sources.jar` de `repo/`.

## Licença

O código deste repositório está sob a [GNU General Public License, versão 3](LICENSE). O JADE, usado como
dependência, é distribuído sob a LGPL, que é compatível com a GPLv3.
