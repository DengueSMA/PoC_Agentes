# Teste de carga: quantos agentes JADE cabem? (28/11/2026)

> Registro de 28/11/2026, trazido de `docs/evidencias/` do repositório TCC1 em 03/12/2026. Os degraus D0 a D4
> citados aqui correspondem aos épicos E0 a E4 da Proposta; o Teste 4 (`BenchMovimento.java`) é o teste do protocolo
> do E3. Os arquivos `.java` ficam fora do Maven (`src/`) e são compilados à mão, como mostra cada seção.

Pergunta: dá para ter cada pessoa (e cada mosquito) de Cascavel como um agente JADE, com a sua própria *thread*?

## Como foi medido

`BenchAgentesJade.java` (nesta pasta) sobe o JADE 4.6.0 sem interface, cria N agentes que só devolvem mensagens e faz
uma rodada de "coordenador envia um pedido a cada agente e espera todas as respostas", como no passo do D0. Mede o
tempo de criação, o número de *threads*, a memória do processo (RSS) e o tempo da rodada.

```bash
javac -cp ~/jade/lib/jade.jar BenchAgentesJade.java
java -Xmx2g -cp ~/jade/lib/jade.jar:. BenchAgentesJade 10000
```

Máquina: notebook da autora, 8 núcleos, 15 GB de RAM (cerca de 4,4 GB livres na hora), OpenJDK 17, Ubuntu 24.04.

## Resultados

| Agentes | Criação | *Threads* | Memória (RSS) | Rodada de mensagens |
|---|---|---|---|---|
| 1.000 | 0,4 s | 1.020 | 212 MB | 35 ms |
| 5.000 | 0,8 s | 5.020 | 334 MB | 242 ms |
| 10.000 | 1,8 s | 10.020 | 458 MB | 382 ms |
| 20.000 | falhou | — | — | — |
| 30.000 | falhou | — | — | — |

O erro em 20.000 foi `OutOfMemoryError: unable to create native thread`. Não faltou memória: o sistema recusou
criar mais *threads*.

## Por que parou

Cada agente JADE é uma *thread* do sistema operacional, e o Linux limita quantas cada grupo de processos pode ter:

| Limite | Valor nesta máquina |
|---|---|
| Programas abertos pelo terminal (systemd, `pids.max` do escopo) | 16.654 |
| Todos os programas do usuário (`user-1000.slice`) | 36.640 |
| `ulimit -u` do usuário | 55.515 |
| Sistema inteiro (`kernel.threads-max`) | 111.031 |

## O que isso significa para Cascavel

- **Memória não é o gargalo:** de 1.000 para 10.000 agentes, a memória subiu cerca de 27 KB por agente.
- **O limite de *threads* é:** as 348 mil pessoas de Cascavel passam de todos os limites acima, inclusive o do
  sistema. Os mosquitos, várias vezes mais numerosos, passam ainda mais.
- **Mesmo subindo os limites** (configuração de administrador ou servidor), extrapolando os números medidos: cerca
  de 9 GB só para os agentes e cerca de 13 s por rodada de mensagens com 348 mil agentes. Com várias rodadas por dia
  simulado, 365 dias por temporada e muitas execuções, uma calibração levaria de semanas a meses (estimativa
  abaixo).
- **Até cerca de 10 mil agentes JADE funciona bem** nesta máquina: serve para as células (centenas a poucos
  milhares) e para testes com uma amostra ou um bairro.

## Teste 2: contêineres no mesmo computador (`BenchContainers.java`)

Rodada "coordenador pede, 5.000 agentes respondem", média das rodadas 2 a 5:

| Onde estão os 5.000 agentes | Tempo por rodada |
|---|---|
| No mesmo contêiner do coordenador | cerca de 115 ms |
| Noutro contêiner, noutro processo Java, mesmo computador | cerca de 260 ms (cerca de 2,2 vezes mais lento) |

Entre computadores diferentes, soma-se o atraso da rede. Dividir em contêineres no **mesmo** computador não ajuda,
porque os limites de *threads* valem para todos os processos do usuário. Em computadores **diferentes**, cada um
traz os seus limites (no padrão, de 16 mil a 36 mil *threads* por usuário), mas a troca de mensagens fica mais lenta.

## Teste 3: opção (b) com Cascavel em tamanho real (`BenchCelulas.java`)

Temos 581 células como agentes JADE (uma por setor censitário) e 348.051 pessoas como agentes leves, ou seja,
objetos com estado e regra própria executados pela célula. Os mosquitos também são agentes leves. A simulação cobre
365 dias com coordenador síncrono, e cada célula avisa 8 vizinhas por dia. As regras são simplificadas (só para
medir custo), e ainda não há deslocamento de pessoas entre células.

| Mosquitos por pessoa (**hipotético**, falta fonte) | Mosquitos | Temporada inteira | Por dia | Memória | *Threads* |
|---|---|---|---|---|---|
| 0 | 0 | 4,6 s | 12,6 ms | 285 MB | 602 |
| 5 | 1.740.255 | 7,9 s | 21,7 ms | 508 MB | 602 |
| 20 | 6.961.020 | 19,8 s | 54,2 ms | 688 MB | 602 |

## Estimativa para a opção (a), tudo como agente JADE

Extrapolação dos testes 1 e 2: cerca de 27 KB por agente no processo, mais cerca de 16 KB de pilha do núcleo do
Linux por *thread*, e 23 a 38 µs por agente em cada rodada de mensagens neste notebook.

| Cenário | Agentes JADE | Memória (processo + núcleo) | Uma rodada de mensagens | Viável? |
|---|---|---|---|---|
| Só pessoas (D3) | 348 mil | cerca de 9 + 6 GB | 8 a 13 s | Servidor de cerca de 64 GB, com limites de *threads* aumentados pelo administrador |
| Pessoas + 5 mosquitos/pessoa (D4) | 2,1 milhões | cerca de 56 + 33 GB | 48 a 80 s | Servidor de cerca de 128 GB ou mais, com limites aumentados |
| Pessoas + 20 mosquitos/pessoa (D4) | 7,3 milhões | cerca de 200 + 117 GB | 3 a 5 min | **Não** num único Linux: passa do teto de 4.194.304 tarefas (`kernel.pid_max`) |

Com várias rodadas por dia, 365 dias por temporada e centenas a milhares de execuções na calibração, a opção (a)
levaria de semanas a meses de computação. A opção (b) faz o mesmo em horas no notebook.

## Teste 4: deslocamento diário entre células (`BenchMovimento.java`)

Opção (b) com movimento. São 581 células JADE, 348.051 pessoas e 365 dias, e 40% das pessoas trabalham noutra célula.
O dia tem três fases, conduzidas pelo coordenador:

1. **Manhã:** cada célula agrupa por destino quem sai e manda uma mensagem por destino, com o número e o estado de
   cada pessoa ("a Maria, suscetível, está aí hoje").
2. **Tarde:** a célula de destino sorteia, com os seus mosquitos, quem foi picado ali e devolve a lista à célula de
   origem.
3. **Noite:** cada célula aplica as regras das suas pessoas (inclusive das que foram picadas fora) e dos seus
   mosquitos e avisa as vizinhas.

| Destino de quem sai | Mosquitos por pessoa (hipotético) | Temporada inteira | Por dia | Mensagens por dia | Memória |
|---|---|---|---|---|---|
| Rede: cerca de 10 destinos por célula (7 próximas + 3 "centros") | 0 | 12,0 s | 33 ms | 13.994 | 585 MB |
| Rede | 5 | 34,5 s | 95 ms | 14.229 | 578 MB |
| Aleatório: qualquer uma das 581 células | 0 | 114,7 s | 314 ms | 121.702 | 1.958 MB |
| Aleatório | 5 | 114,2 s | 313 ms | 122.706 | 1.705 MB |

O custo depende de **quantos destinos** cada célula tem, e não de quantas pessoas se deslocam: pessoas com o mesmo
destino viajam na mesma mensagem. A rede de lugares, portanto, também define o custo de comunicação.
