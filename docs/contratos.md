# PMPU · M3 – Cenário, componentes e contratos

> Documento de referência do grupo para o M3. Define **o que está fora das "caixas negras"**
> (mensagens, tópicos, endpoints) para que cada um possa trabalhar na sua parte sem bloquear os outros.

## 1. Cenário

**Atualização em tempo real dos ecrãs dos postes das paragens quando há um imprevisto.**

O técnico municipal regista um imprevisto **localizado**: escolhe a linha, o sentido e a paragem (ou o troço)
onde ocorre, e o tipo (atraso, corte de via, desvio, paragem suprimida). Em **menos de 10 s (RNF02)** os ecrãs
das paragens afetadas mostram o aviso e as próximas passagens com a **hora prevista riscada e a nova hora**:

| Tipo | Paragens antes do local | Local | Paragens depois do local |
|---|---|---|---|
| Atraso | sem alteração | +atraso | +atraso |
| Desvio | sem alteração | aviso (+atraso, se indicado) | aviso (+atraso, se indicado) |
| Corte de via (troço de A a B) | sem alteração | A…B: **sem serviço** | +atraso, se indicado |
| Paragem suprimida | sem alteração | **sem serviço** | sem alteração |

Que **passagens** mudam nessas paragens depende do **âmbito** escolhido pelo técnico:

| Âmbito | O técnico escolhe | Passagens afetadas | Encerra-se sozinho | Por defeito em |
|---|---|---|---|---|
| **Viagem** | hora de partida + autocarro | só as dessa viagem | quando o autocarro chega ao fim da linha (+atraso) | Atraso |
| **Período** | início e fim (ou duração, a começar agora) | as das viagens que passam no **local** dentro do intervalo | no fim do período | Corte de via, desvio, paragem suprimida |

As restantes passagens mantêm a hora prevista. O outro sentido da linha e as outras linhas não mudam.
Quando o imprevisto é encerrado (pelo técnico ou automaticamente), as mesmas paragens recebem "serviço normalizado"
e voltam ao horário normal. A regra está num só sítio: `GeradorAvisos`; o encerramento automático no `EncerramentoAutomatico`.

Casos de uso: **UC3.2** (Registar imprevisto e atualizar postes) com apoio de **UC6.1** (permissões por município).
RNF demonstrados: **RNF02** (< 10 s), **RNF09** (jurisdição municipal), **RNF10** (auditoria), **RNF11** (falha de um poste não afeta os outros).

## 2. Componentes (do diagrama de deployment)

Nomes dos componentes (retângulos) do diagrama de deployment do M2 (relatório, Figura 38) e dos objetos 4SRS (micropasso 2vii).
Cada componente tem 1 diagrama de classes + 1 de sequência ou de atividade em [`docs/diagramas/`](diagramas/README.md).

| # | Componente (deployment) | Nó | Objeto(s) 4SRS | Classes no código | Diagramas |
|---|---|---|---|---|---|
| 01 | Painel Técnico e Governação | Posto de Trabalho Autárquico | {O3.2.1.i} Interface de Gestão de Imprevistos | `painel.html`, `IncidenteController`, `PedidoIncidente`, `PedidoEncerrar`, `Previsao` | Classes + Sequência |
| 02 | (P7) Admin, RBAC e Logs | Application Cluster | {O6.1.1.c} Controlador de Entidades, Acessos e Permissões (RBAC) · {O6.2.c} Controlador de Auditorias e Logs | `RbacProtectionProxy`, `AuditoriaService`, `AuditoriaController`, `RegistoAuditoria` | Classes + Sequência |
| 03 | (P4) Imprevistos e Postes | Application Cluster | {O3.2.1.c} Controlador de Imprevistos e Postes Informativos | `IncidenteServiceImpl`, `Incidente`, `IncidenteRepository`, `EncerramentoAutomatico`, `GeradorAvisos`, `Ocorrencia`, `RedeService` | Classes + Atividade (o que cada paragem mostra) |
| 04 | Apache Camel (DC01) | Application Cluster | – (rotas dos pipes and filters) | `IncidentesRoutes` (R1–R3 + Dead Letter Channel E1), `AuditoriaRoutes` (A1, A2, E2), `SimuladorRoutes` (S1–S3), `ValidadorEsquema`, `MensagemRejeitada` | Classes + Atividade |
| 05 | Tópicos de Eventos (Pipes, DC02) | Broker «Kafka Cluster» | – (pipes) | tópicos `pmpu.*`; `EventoIncidente`, `AvisoPoste`, `PosicaoAutocarro`, `EventoAuditoria`, `MensagemRejeitada` | Classes (mensagens) + Sequência |
| 06 | Painel Digital e Heartbeat | Poste Informativo (IoT) | {O3.2.2.i} Interface de Postes Informativos e Notificações | `CentralAvisos`, `ObservadorAvisos`, `EcraPoste`, `MedidorLatencia`, `PosteController`, `poste.html` | Classes (Observer) + Sequência |
| 07 | PostGIS «Base Geoespacial» (no protótipo: PostgreSQL) | Data & Event Tier | {O3.2.1.d}, {O6.1.1.d}, {O6.2.d}, rede {O2.1.1.d} | entidades JPA, `CarregadorRede` | Modelo de dados |
| 08 | (P3) Simulador Sintético | Application Cluster | – (lê {O2.1.1.d} e {O3.2.1.d}) | `SimuladorService`, `CalculadorPosicaoStrategy`, `PosicaoSimuladaStrategy`, `PosicaoGpsRealStrategy`, `PosicaoAutocarro`, `EstadoAutocarro`, `CachePosicoes`, `SimuladorController` | Classes (Strategy) + Sequência |

### 2.1 Fichas de interface (caixas negras)

Só o que entra e o que sai de cada componente; o interior está nos diagramas. "Síncrono" = chamada que espera
resposta (HTTP ou Java); "assíncrono" = mensagem num canal (Camel `direct:` ou tópico Kafka) ou evento SSE.

**01 · Painel Técnico e Governação {O3.2.1.i}** – o técnico municipal regista, pré-visualiza e encerra imprevistos
e acompanha os postes.

| | Canal | Mensagem |
|---|---|---|
| Recebe | HTTP `POST /api/incidentes/previsao` e `POST /api/incidentes` (do browser) | `PedidoIncidente` (5.1) |
| Recebe | HTTP `POST /api/incidentes/{id}/encerrar` | `PedidoEncerrar` `{ "tecnico" }` |
| Recebe | HTTP `GET /api/rede`, `/api/incidentes/ativos`, `/api/postes/ligados`, `/api/postes/avisos`, `/api/metricas/latencia`, `/api/auditoria` (de 2 em 2 s) | rede, imprevistos, ecrãs ligados, avisos por poste, RNF02, registos |
| Recebe | HTTP `GET /api/simulador/posicoes` e SSE `GET /api/simulador/stream` (mapa Leaflet.js integrado) | `PosicaoAutocarro` (5.6) em tempo real |
| Entrega | chamada síncrona a (P7) `IncidenteService.registar` / `encerrar` | `PedidoIncidente` / id + técnico |
| Entrega | chamada síncrona a (P4) `GeradorAvisos.prever` | `Ocorrencia` → `Previsao` (5.1) |
| Entrega | resposta HTTP ao browser | **201** `Incidente` · **400** / **403** `{ "erro", "mensagem" }` · **200** `Previsao` |

**02 · (P7) Admin, RBAC e Logs {O6.1.1.c} {O6.2.c}** – deixa passar só os pedidos de técnicos com jurisdição na
linha (RNF09) e guarda o registo de todas as operações (RNF10).

| | Canal | Mensagem |
|---|---|---|
| Recebe | chamada síncrona do Painel (`IncidenteService`) | `registar(PedidoIncidente)`, `encerrar(id, tecnico)` |
| Recebe | chamada síncrona `AuditoriaService.registar(...)` (do P4 e do próprio P7) | ação, autor, município, alvo, resultado, detalhes |
| Recebe | Kafka `pmpu.auditoria` (rota A2), onde também publicam o Wire Tap da R2 (`AVISOS_GERADOS`) e a E2 (`DLQ_ERRO`) | `EventoAuditoria` (5.5) |
| Entrega | chamada síncrona ao (P4) `IncidenteServiceImpl`, se autorizado | o mesmo pedido |
| Entrega | exceção `AcessoNegadoException` → **403** no Painel, se não autorizado | `{ "erro": "ACESSO_NEGADO", ... }` |
| Entrega | Camel `direct:auditoria` (rota A1, só o `AuditoriaService` lá escreve) → Kafka `pmpu.auditoria` → tabela `auditoria` | `EventoAuditoria` → `RegistoAuditoria` |
| Entrega | HTTP `GET /api/auditoria` | últimos 100 `RegistoAuditoria` |

**03 · (P4) Imprevistos e Postes {O3.2.1.c}** – grava o imprevisto e decide o que cada paragem mostra (efeito e
passagens afetadas); encerra sozinho os imprevistos que terminaram.

| | Canal | Mensagem |
|---|---|---|
| Recebe | chamada síncrona do (P7), já autorizada | `registar(PedidoIncidente)`, `encerrar(id, tecnico)` |
| Recebe | chamada síncrona do Painel (pré-visualização) e do Poste (estado ao ligar) | `Ocorrencia` / `Incidente` |
| Recebe | chamada da rota R2 (bean) | `EventoIncidente` (5.2) |
| Recebe | temporizador de 15 s | – |
| Entrega | JDBC, tabela `incidentes` | `Incidente` |
| Entrega | Camel `direct:publicar-incidente` (R1) | `EventoIncidente` `CRIADO` / `ENCERRADO` |
| Entrega | resultado à rota R2 | lista de `AvisoPoste` (1 por poste afetado) |
| Entrega | ao Painel / ao Poste | `Previsao` / lista de `AvisoPoste` recalculados |
| Entrega | (P7) `AuditoriaService` | `INCIDENTE_REGISTADO`, `INCIDENTE_ENCERRADO` |

**04 · Apache Camel (DC01)** – liga os componentes por mensagens: publica, valida, ignora repetidos, divide por
poste e entrega; o que falha vai para o Dead Letter Channel.

| | Canal | Mensagem |
|---|---|---|
| Recebe | `direct:publicar-incidente` (só do P4 `IncidenteServiceImpl`; nenhuma rota escreve aqui) | `EventoIncidente` |
| Recebe | Kafka `pmpu.incidentes` (grupo `pmpu-gerador-avisos`, 3 consumidores – secção 3.2) | `EventoIncidente` (JSON) |
| Recebe | Kafka `pmpu.postes.avisos` (grupo `pmpu-central-avisos`) | `AvisoPoste` (JSON) |
| Recebe | `direct:auditoria` (só do `AuditoriaService`), Kafka `pmpu.auditoria` (grupo `pmpu-auditoria`), Kafka `pmpu.erros` (grupo `pmpu-erros`) | `EventoAuditoria`, `MensagemRejeitada` |
| Recebe | temporizador `timer:simulador` (15 s por defeito / 3 s demo), Kafka `pmpu.incidentes` (grupo `pmpu-simulador-incidentes`) e Kafka `pmpu.autocarros.posicoes` (grupo `pmpu-simulador-mapa`) | disparo de simulação, `PosicaoAutocarro` (JSON) |
| Entrega | Kafka `pmpu.incidentes`, chave `linhaId` | `EventoIncidente` |
| Entrega | Kafka `pmpu.postes.avisos`, chave `posteId` | `AvisoPoste` |
| Entrega | Kafka `pmpu.autocarros.posicoes`, chave `autocarroId` | `PosicaoAutocarro` |
| Entrega | chamada `CentralAvisos.notificar` (Painel Digital) e `CachePosicoes.atualizar` (P3) | `AvisoPoste`, `PosicaoAutocarro` |
| Entrega | Kafka `pmpu.erros` (Dead Letter Channel) e `pmpu.auditoria` | `MensagemRejeitada` (5.4), `EventoAuditoria` |

**05 · Tópicos de Eventos (DC02)** – canais assíncronos e persistentes entre os filtros; a chave de partição
garante a ordem por linha e por poste. Ver a tabela da secção 4 (produtor, consumidor, chave e retenção).

**06 · Painel Digital e Heartbeat {O3.2.2.i}** – mostra no ecrã da paragem as próximas passagens e os avisos,
e deteta os ecrãs que se desligam.

| | Canal | Mensagem |
|---|---|---|
| Recebe | chamada `CentralAvisos.notificar` (da rota R3) | `AvisoPoste` |
| Recebe | HTTP `GET /api/postes/{posteId}/stream` (o browser liga-se) | – |
| Recebe | HTTP `GET /api/rede/postes/{posteId}` (browser) | serviços e horas de passagem da paragem |
| Entrega | SSE `estado` ao ligar/religar | lista de `AvisoPoste` ativos, recalculados |
| Entrega | SSE `aviso` | `AvisoPoste` (5.3) |
| Entrega | SSE `ping` de 10 em 10 s (heartbeat) | `{ "t": ms }` |
| Entrega | HTTP `GET /api/postes/ligados`, `GET /api/metricas/latencia` (ao Painel) | ecrãs por poste; tempos de entrega (RNF02) |

**07 · Base de dados (PostgreSQL)** – guarda a rede, os imprevistos e a auditoria. Recebe e entrega por JDBC (JPA)
as entidades da secção 7; não fala com mais nenhum componente.

**08 · (P3) Simulador Sintético** – calcula periodicamente a posição dos autocarros em circulação (interpolação linear
com base nas partidas da BD e nos imprevistos ativos, ou telemetria GPS real no futuro via padrão **Strategy**), publica
em `pmpu.autocarros.posicoes`, mantém a última posição em memória (`CachePosicoes`) e difunde-a por SSE para o mapa
Leaflet.js integrado no Painel Técnico ({O3.2.1.i}).

| | Canal | Mensagem |
|---|---|---|
| Recebe | chamada das rotas S1 (temporizador configurável) e S3 (evento em `pmpu.incidentes`) a `SimuladorService.calcularPosicoes` | – |
| Recebe | chamada da rota S2 (`CachePosicoes.atualizar`) após consumo de `pmpu.autocarros.posicoes` | `PosicaoAutocarro` (5.6) |
| Recebe | HTTP `GET /api/simulador/posicoes` e `GET /api/simulador/stream` (do Painel Técnico) | – |
| Entrega | resultado às rotas S1/S3 → Kafka `pmpu.autocarros.posicoes` (chave `autocarroId`) | lista de `PosicaoAutocarro` |
| Entrega | HTTP `200` (`List<PosicaoAutocarro>`) e SSE `estado` / `posicao` / `ping` ao mapa do Painel | `PosicaoAutocarro` (5.6) |

**Ficam de fora:** P1 (planeamento/mapa), P2 (MAP/NAP), P5 (tarifário), P6 (procura), App do passageiro, MAP e NAP.

**Diferença em relação ao M2 (para a revisão da arquitetura):** no deployment os postes ligam-se por MQTT (4G/5G);
no protótipo cada poste é simulado por um **browser** ligado por **SSE (Server-Sent Events)**. A base de dados é
PostgreSQL simples (o PostGIS fica para produção, para consultas geográficas).

## 3. Fluxo (Pipes and Filters)

```
Painel do técnico ──POST /api/incidentes/previsao──▶ GeradorAvisos.prever()  (só leitura: o que cada paragem vai mostrar)
Painel do técnico ──POST /api/incidentes──▶ IncidenteController
     ▶ RbacProtectionProxy (síncrono: pode mexer nesta linha?)  ── não ──▶ 403 + auditoria ACESSO_NEGADO
     ▶ IncidenteServiceImpl: valida o local (linha/sentido/paragem), grava em "incidentes" e responde 201 ao técnico
     ▶ R1 (Camel) ──▶ [pmpu.incidentes, chave=linhaId]
     ▶ R2 (Camel, 3 consumidores): valida esquema/versão e local → ignora repetidos → calcula o efeito em cada
                   paragem do percurso e gera 1 aviso por poste afetado (Splitter) ──▶ [pmpu.postes.avisos, chave=posteId]
                   └─ Wire Tap ──▶ [pmpu.auditoria] (AVISOS_GERADOS)
     ▶ R3 (Camel) ▶ CentralAvisos.notificar()  (Observer)
     ▶ EcraPoste (um por browser ligado) ──SSE──▶ poste.html
Erros (2 novas tentativas falhadas) ──▶ [pmpu.erros] (Dead Letter Channel E1) ──▶ E2 ──▶ [pmpu.auditoria] (DLQ_ERRO)
Auditoria (AuditoriaService ▶ A1, Wire Tap da R2, E2) ──▶ [pmpu.auditoria] ──▶ A2 ──▶ tabela "auditoria"

Simulador (P3):
timer (15 s / 3 s demo) ──▶ S1 (Camel) ▶ SimuladorService (Strategy) ▶ Splitter ──▶ [pmpu.autocarros.posicoes, chave=autocarroId]
[pmpu.incidentes]       ──▶ S3 (Camel) ▶ SimuladorService (Strategy) ▶ Splitter ──▶ [pmpu.autocarros.posicoes, chave=autocarroId]
     ▶ S2 (Camel) ▶ CachePosicoes (ConcurrentHashMap) ──SSE (/api/simulador/stream)──▶ mapa Leaflet no painel.html
```

### 3.1 Rotas Camel: só comunicam por tópicos

O guião pede que **uma rota não chame outra diretamente**. Por isso nenhuma rota consome de um `direct:`/`seda:`
para onde outra rota produz: entre rotas há sempre um tópico Kafka. Um serviço Java pode entregar uma mensagem
a uma rota ou a um tópico com `ProducerTemplate` (é a entrada do pipeline, não uma rota a chamar outra).

| Rota | Entrada | Faz | Saída |
|---|---|---|---|
| **R1** `R1-publicar-incidente` | `direct:publicar-incidente` (só o `IncidenteServiceImpl` escreve aqui) | chave = `linhaId`, JSON | Kafka `pmpu.incidentes` |
| **R2** `R2-gerar-avisos` | Kafka `pmpu.incidentes` (grupo `pmpu-gerador-avisos`, 3 consumidores) | valida esquema/versão (`ValidadorEsquema`) e local (`GeradorAvisos.validarEvento`), Idempotent Consumer, `GeradorAvisos.gerar`, Wire Tap, Splitter | Kafka `pmpu.postes.avisos` (chave `posteId`); Wire Tap → Kafka `pmpu.auditoria` |
| **R3** `R3-entregar-avisos` | Kafka `pmpu.postes.avisos` (grupo `pmpu-central-avisos`) | JSON → `AvisoPoste` | `CentralAvisos.notificar` (Observer) |
| **E1** Dead Letter Channel | erro em R1, R2 ou R3 depois de 2 novas tentativas (500 ms) | monta a `MensagemRejeitada` (5.4) | Kafka `pmpu.erros` |
| **E2** `E2-registar-erros` | Kafka `pmpu.erros` (grupo `pmpu-erros`) | `MensagemRejeitada` → `EventoAuditoria` `DLQ_ERRO` | Kafka `pmpu.auditoria` |
| **A1** `A1-publicar-auditoria` | `direct:auditoria` (só o `AuditoriaService` escreve aqui) | JSON | Kafka `pmpu.auditoria` |
| **A2** `A2-guardar-auditoria` | Kafka `pmpu.auditoria` (grupo `pmpu-auditoria`) | grava o registo | tabela `auditoria` |
| **S1** `S1-publicar-posicoes` | temporizador `timer:simulador` (15 s / 3 s demo) | `SimuladorService.calcularPosicoes` (Strategy), Splitter | Kafka `pmpu.autocarros.posicoes` (chave `autocarroId`) |
| **S2** `S2-consumir-posicoes` | Kafka `pmpu.autocarros.posicoes` (grupo `pmpu-simulador-mapa`) | `CachePosicoes.atualizar` | SSE do mapa |
| **S3** `S3-reagir-incidente` | Kafka `pmpu.incidentes` (grupo `pmpu-simulador-incidentes`) | o mesmo cálculo da S1, logo a seguir a um imprevisto | Kafka `pmpu.autocarros.posicoes` |

**O que mudou em relação à versão anterior** (que tinha ligações `direct:` entre rotas):
- **A3** (`direct:auditar-avisos`) desapareceu: o **Wire Tap da R2** publica diretamente em `pmpu.auditoria`
  (o `onPrepare` do Wire Tap transforma a cópia da lista de avisos no `EventoAuditoria` `AVISOS_GERADOS`).
- **E1** deixou de ser uma rota (`direct:erro`): o **Dead Letter Channel** das rotas R1–R3 publica diretamente em
  `pmpu.erros` (o `onPrepareFailure` monta a mensagem com a mensagem original, o motivo, o componente e o instante).
- **E2** publica diretamente em `pmpu.auditoria` (antes enviava para `direct:auditoria`).
- **S1**: o temporizador e o cálculo das posições ficam na mesma rota (antes eram duas, ligadas por `direct:simular-posicoes`).
- **S3** faz o mesmo cálculo da S1 em vez de lhe enviar a mensagem (os passos comuns estão num método Java,
  `SimuladorRoutes.calcularEPublicar`, que só serve para não repetir código na definição das duas rotas).
- **R1** e **A1** mantêm-se: começam num `direct:`, mas só um serviço Java (`IncidenteServiceImpl` / `AuditoriaService`)
  lá escreve.

### 3.2 Réplicas da R2 (consumidores no mesmo grupo)

A R2 lê `pmpu.incidentes` com **3 consumidores no mesmo grupo** (`pmpu-gerador-avisos`), com a opção
`consumersCount` do componente Kafka do Camel. O número vem do `application.yml` (`pmpu.r2.consumidores: 3`).
O tópico tem 3 partições e o Kafka dá a cada consumidor do grupo partições diferentes: cada consumidor fica com uma,
e os imprevistos de linhas diferentes são tratados em paralelo. O log da R2 mostra a partição e o consumidor
(thread) que tratou cada evento.

**A ordem por linha mantém-se:** a R1 publica com chave = `linhaId`, por isso todos os eventos da mesma linha vão
para a mesma partição; uma partição só é lida por um consumidor do grupo, um evento de cada vez. Um `ENCERRADO`
nunca é tratado antes do `CRIADO` da mesma linha. Com mais de 3 consumidores, os que sobram ficam parados
(para crescer mais é preciso aumentar o número de partições).

**Teste de elasticidade (ferramenta de teste, fora do cenário):** com `pmpu.carga.ativo=true`, `POST /api/teste/carga?porSegundo=N&segundos=S`
publica N imprevistos por segundo diretamente em `pmpu.incidentes` (pelas 6 linhas). O atraso lê-se em
`GET /api/metricas/latencia` (desde o arranque, por isso reinicia-se a aplicação entre medições):
```
mvn spring-boot:run "-Dspring-boot.run.arguments=--pmpu.carga.ativo=true --pmpu.r2.consumidores=1"
curl -X POST "http://localhost:8080/api/teste/carga?porSegundo=20&segundos=30"
curl http://localhost:8080/api/metricas/latencia
```
e repete-se com `--pmpu.r2.consumidores=3`. Primeira medição (15/12, 20 imprevistos/s durante 10 s, portátil de
desenvolvimento): a R2 tratou os 200 eventos em 14,8 s com 1 consumidor e em 12,8 s com 3. Só 2 dos 3 consumidores
trabalharam, porque as chaves das 6 linhas caem em apenas 2 das 3 partições (o Kafka escolhe a partição pelo *hash*
da chave), e o atraso até ao poste ficou dominado pela R3 (um só consumidor para ~430 avisos). Ou seja: as réplicas
só ajudam até ao número de partições com chaves diferentes, e o passo seguinte seria replicar também a R3.
Os eventos de carga não ficam na tabela `incidentes`, mas os avisos
chegam aos ecrãs abertos: **não usar durante a demo**.

### 3.3 Rastreio nos logs

Cada rota escreve uma linha por passo importante, sempre com o **nome da rota** e o **`eventId`** (ou o `avisoId` /
`autocarroId`). Para seguir um imprevisto desde o painel até ao poste, procura-se o `eventId` no log:
```
R1-publicar-incidente | eventId=6b1f… | CRIADO INC-3F9A12BC na linha L1 publicado em pmpu.incidentes
R2-gerar-avisos       | eventId=6b1f… | recebido (linha L1, partição 2, consumidor "Camel (pmpu-camel) thread #12 - KafkaConsumer[pmpu.incidentes]")
R2-gerar-avisos       | eventId=6b1f… | 3 avisos gerados -> [POSTE-GMR-03, POSTE-GMR-02, POSTE-GMR-01]
R3-entregar-avisos    | eventId=6b1f… avisoId=6b1f…:POSTE-GMR-03 | entregue à CentralAvisos (CRIADO ATRASADO no POSTE-GMR-03)
S3-reagir-incidente   | eventId=6b1f… | imprevisto detetado em pmpu.incidentes – a recalcular posições da frota
```
Um repetido aparece como `R2-gerar-avisos | eventId=… | repetido: ignorado`; uma mensagem rejeitada como
`E1-dead-letter | eventId=… | mensagem rejeitada na R2-gerar-avisos -> pmpu.erros: <motivo>` e depois na E2.
As rotas do simulador (S1, S2) escrevem uma linha por autocarro só em `DEBUG`, para não encher o log
(`logging.level.S1-publicar-posicoes: DEBUG`).

### 3.4 Teste de recombinação

**O que é:** prova da propriedade 5 do Pipes and Filters do M2 (recombinação): insere-se um filter novo entre a R2 e
a R3 sem mudar a lógica das rotas existentes. O filter é a rota **R2b** `R2b-monitorizar-avisos`
(`RecombinacaoRoutes.java`): lê `pmpu.postes.avisos` (grupo próprio, `pmpu-monitor-avisos`), conta os avisos por
poste, escreve no log o nome da rota, o `eventId`, o `avisoId` e a contagem, e publica o aviso **sem o alterar** em
`pmpu.postes.avisos.filtrados`, com a mesma chave (`posteId`).
```
desligado (por defeito):  R2 → [pmpu.postes.avisos] → R3
ligado:                   R2 → [pmpu.postes.avisos] → R2b → [pmpu.postes.avisos.filtrados] → R3
```
**Como ligar/desligar:** interruptor `pmpu.recombinacao.ativo` no `application.yml` (`false` por defeito e na demo).
Com `false` a R2b existe mas não arranca ("Disabled" no arranque) e a R3 lê `pmpu.postes.avisos`; com `true` a R2b
arranca e a R3 lê `pmpu.postes.avisos.filtrados`. Sem mexer no ficheiro:
`mvn spring-boot:run "-Dspring-boot.run.arguments=--pmpu.recombinacao.ativo=true"`.
O tópico novo é criado pelo `kafka-init` (3 partições, 1 dia, como `pmpu.postes.avisos`).

**O que mudou nas rotas existentes:** a R2 e a R3 usavam a mesma propriedade (`pmpu.topicos.avisos`). A R2 continua
igual (escreve em `pmpu.topicos.avisos`); na R3 só mudou o tópico de entrada, que passou a ser um campo próprio
(`topicoEntradaR3`) escolhido pela configuração: `pmpu.topicos.avisos` ou `pmpu.topicos.avisos-filtrados`,
consoante o interruptor. Em `IncidentesRoutes.java` são 4 linhas acrescentadas e 1 alterada; a lógica da R2 e da R3
não mudou. A R3 deixa de saber de onde vêm os avisos: basta-lhe que sejam `AvisoPoste` com chave `posteId`.

**Resultado (16/12):** `mvn test` com 52 testes a passar (os 50 anteriores e 2 novos em `RecombinacaoCamelTest`: o
aviso sai igual e com a mesma chave no tópico novo; com o interruptor ligado a R3 lê o tópico novo). Teste manual
com um atraso na L1 (Caldas das Taipas): com `false` tudo igual a antes (R1 → R2 → R3, Taipas recebe o aviso,
Gualtar não muda, tópico novo vazio); com `true` o log mostra R1 → R2 → R2b → R3 com o mesmo `eventId`, os postes
recebem os avisos (criar e encerrar), `pmpu.postes.avisos.filtrados` tem as mensagens iguais às de
`pmpu.postes.avisos` (mesma chave, partição e corpo) e a R2b acrescenta poucos milissegundos (~5 ms por aviso).

**Cuidado ao mudar o interruptor:** cada consumidor guarda no Kafka onde ficou. Na primeira vez que se liga, a R2b
começa nos avisos novos (`autoOffsetReset=latest`), mas ao voltar a `false` a R3 retomaria `pmpu.postes.avisos` onde
tinha ficado e voltaria a entregar os avisos do ensaio. Depois de um ensaio, com a aplicação parada, avança-se a R3:
`kafka-consumer-groups.sh --group pmpu-central-avisos --topic pmpu.postes.avisos --reset-offsets --to-latest --execute`
(dentro do contentor `pmpu-kafka`).

## 4. Tópicos Kafka

| Tópico | Chave | Produtor | Consumidor (grupo) | Conteúdo | Retenção |
|---|---|---|---|---|---|
| `pmpu.incidentes` | `linhaId` | R1 (`IncidenteServiceImpl`) | R2 (`pmpu-gerador-avisos`, 3 consumidores), S3 (`pmpu-simulador-incidentes`) | `EventoIncidente` | 7 dias |
| `pmpu.postes.avisos` | `posteId` | R2 | R3 → `CentralAvisos` (`pmpu-central-avisos`); com o teste de recombinação, R2b (`pmpu-monitor-avisos`) | `AvisoPoste` | 1 dia |
| `pmpu.postes.avisos.filtrados` | `posteId` | R2b (só com `pmpu.recombinacao.ativo=true`, secção 3.4) | R3 (`pmpu-central-avisos`), só com o interruptor ligado | `AvisoPoste` (igual) | 1 dia |
| `pmpu.autocarros.posicoes` | `autocarroId` | S1 e S3 (`SimuladorService`) | S2 → `CachePosicoes` (`pmpu-simulador-mapa`) | `PosicaoAutocarro` | 1 dia |
| `pmpu.auditoria` | – | A1 (`AuditoriaService`), Wire Tap da R2, E2 | A2 → tabela `auditoria` (`pmpu-auditoria`) | `EventoAuditoria` | 7 dias |
| `pmpu.erros` | – | Dead Letter Channel (E1) das rotas R1–R3 | E2 → `pmpu.auditoria` (`pmpu-erros`) | `MensagemRejeitada` | 30 dias |

3 partições por tópico. A retenção é configurada no `docker-compose.yml` (serviço `kafka-init`, `retention.ms`);
a justificação está na secção 7.2.

## 5. Mensagens (JSON)

**Versão do esquema.** Todas as mensagens que passam nos tópicos começam com dois campos que dizem o formato:

| Campo | Tipo | Exemplo | Para quê |
|---|---|---|---|
| `esquema` | string | `"EventoIncidente"` | nome do formato da mensagem |
| `versao` | int | `1` | versão desse formato; sobe quando o formato muda de forma incompatível |

| Mensagem | Tópico | `esquema` | `versao` |
|---|---|---|---|
| Evento de imprevisto (5.2) | `pmpu.incidentes` | `EventoIncidente` | 1 |
| Aviso para o poste (5.3) | `pmpu.postes.avisos` (e SSE `aviso`/`estado`) | `AvisoPoste` | 1 |
| Rejeição (5.4) | `pmpu.erros` | `MensagemRejeitada` | 1 |
| Auditoria (5.5) | `pmpu.auditoria` | `EventoAuditoria` | 1 |
| Posição de autocarro (5.6) | `pmpu.autocarros.posicoes` (e SSE `posicao`/`estado`) | `PosicaoAutocarro` | 1 |

A rota **R2** só aceita `EventoIncidente` na versão 1 (`ValidadorEsquema`): um evento com esquema em falta, esquema
desconhecido ou versão não suportada falha e vai para o Dead Letter Channel (`pmpu.erros`), como uma linha que não existe.
No código, cada mensagem é um `record` Java com as constantes `ESQUEMA` e `VERSAO`, e um construtor que as preenche.
Os pedidos HTTP do painel (5.1) não levam versão: não passam em tópicos.

### 5.1 Entrada – pedido do técnico (`POST /api/incidentes`)
```json
{
  "tecnico": "tecnico.braga",
  "linhaId": "L1",
  "sentido": "IDA",
  "posteId": "POSTE-BRG-02",
  "posteFimId": "POSTE-GMR-03",
  "tipo": "CORTE_VIA",
  "atrasoMin": 10,
  "descricao": "Obras na EN101",
  "ambito": "PERIODO",
  "inicio": 1797501600000,
  "fim": 1797505200000
}
```
Atraso numa só viagem (o mesmo pedido, com os campos da viagem em vez dos do período):
```json
{ "tecnico": "tecnico.braga", "linhaId": "L1", "sentido": "IDA", "posteId": "POSTE-GMR-03",
  "tipo": "ATRASO", "atrasoMin": 15, "ambito": "VIAGEM", "partida": "10:00", "autocarro": "AA-11-BG" }
```
- `ambito` ∈ `VIAGEM`, `PERIODO`. Se vier vazio: `VIAGEM` no `ATRASO`, `PERIODO` nos outros tipos.
- **Viagem:** `partida` ("HH:mm", tem de existir em `partidas` para essa linha/sentido) e `autocarro` (matrícula afeta à linha)
  são obrigatórios. O dia é o primeiro em que essa viagem ainda não chegou ao fim da linha (contando com o atraso).
- **Período:** `inicio` (ms; vazio = agora) e `fim` (ms) **ou** `duracaoMin`. Máximo 12 h; o fim tem de ser no futuro.
- `tipo` ∈ `ATRASO`, `CORTE_VIA`, `DESVIO`, `PARAGEM_SUPRIMIDA`; `sentido` ∈ `IDA`, `VOLTA`.
- `posteId` = paragem onde ocorre (no corte de via, início do troço). `posteFimId` = fim do troço, **só no corte de via**
  (nos outros tipos é ignorado; `null` = só a paragem `posteId`). Ambas têm de pertencer ao percurso desse sentido, por esta ordem.
- `atrasoMin`: obrigatório (≥ 1) no `ATRASO`; opcional no `DESVIO` e no `CORTE_VIA`; ignorado na `PARAGEM_SUPRIMIDA`. Máximo 240.

Resposta **201** (imprevisto gravado):
```json
{ "id": "INC-3F9A12BC", "linhaId": "L1", "sentido": "IDA", "posteId": "POSTE-BRG-02", "posteFimId": "POSTE-GMR-03",
  "tipo": "CORTE_VIA", "atrasoMin": 10, "descricao": "Obras na EN101",
  "ambito": "PERIODO", "partida": null, "autocarro": null, "inicio": 1797501600000, "fim": 1797505200000,
  "tecnico": "tecnico.braga", "municipio": "Braga", "ativo": true, "criadoEm": 1797501620000, "encerradoEm": null }
```
Resposta **403** (fora da jurisdição – a linha não tem nenhuma paragem no concelho do técnico):
```json
{ "erro": "ACESSO_NEGADO", "mensagem": "O técnico tecnico.barcelos (Barcelos) não tem permissão para alterar a linha L1." }
```
Resposta **400** (pedido inválido):
```json
{ "erro": "PEDIDO_INVALIDO", "mensagem": "A paragem POSTE-VCT-01 não faz parte da linha L1 no sentido IDA." }
```

Encerrar: `POST /api/incidentes/{id}/encerrar` com `{ "tecnico": "tecnico.braga" }`.

**Pré-visualização:** `POST /api/incidentes/previsao` recebe o mesmo JSON e devolve, sem gravar nada, o que **cada**
paragem do percurso vai mostrar (incluindo as que ficam sem alteração) e como o âmbito foi interpretado
(que viagem, de que dia; que período). Usa o mesmo cálculo da rota R2. No exemplo (corte de via registado às 10:00, período 10:00–11:00),
as viagens afetadas são as que passam em Gualtar (o local) entre as 10:00 e as 11:00: as das 10:00 e das 10:30.
```json
{ "linhaId": "L1", "sentido": "IDA", "destino": "Guimarães – Toural", "atrasoMin": 10,
  "ambito": "PERIODO", "partida": null, "autocarro": null, "inicio": 1797501600000, "fim": 1797505200000,
  "paragens": [
    { "posteId": "POSTE-BRG-01", "nome": "Braga – Central", "ordem": 1, "efeito": "SEM_ALTERACAO",
      "mensagem": null, "passagens": [] },
    { "posteId": "POSTE-BRG-02", "nome": "Braga – Gualtar", "ordem": 2, "efeito": "SEM_SERVICO",
      "mensagem": "Linha L1 → Guimarães – Toural: sem serviço nesta paragem (corte de via entre Braga – Gualtar e Guimarães – Caldas das Taipas). Até às 11:00. Obras na EN101",
      "passagens": [ { "horaPrevista": "10:10", "novaHora": null }, { "horaPrevista": "10:40", "novaHora": null } ] },
    { "posteId": "POSTE-GMR-03", "nome": "Guimarães – Caldas das Taipas", "ordem": 3, "efeito": "SEM_SERVICO",
      "mensagem": "Linha L1 → Guimarães – Toural: sem serviço nesta paragem (corte de via entre Braga – Gualtar e Guimarães – Caldas das Taipas). Até às 11:00. Obras na EN101",
      "passagens": [ { "horaPrevista": "10:22", "novaHora": null }, { "horaPrevista": "10:52", "novaHora": null } ] },
    { "posteId": "POSTE-GMR-02", "nome": "Guimarães – Azurém", "ordem": 4, "efeito": "ATRASADO",
      "mensagem": "Linha L1 → Guimarães – Toural: atraso de 10 min devido ao corte de via entre Braga – Gualtar e Guimarães – Caldas das Taipas. Até às 11:00. Obras na EN101",
      "passagens": [ { "horaPrevista": "10:34", "novaHora": "10:44" }, { "horaPrevista": "11:04", "novaHora": "11:14" } ] },
    { "posteId": "POSTE-GMR-01", "nome": "Guimarães – Toural", "ordem": 5, "efeito": "ATRASADO",
      "mensagem": "Linha L1 → Guimarães – Toural: atraso de 10 min devido ao corte de via entre … Até às 11:00. Obras na EN101",
      "passagens": [ { "horaPrevista": "10:40", "novaHora": "10:50" }, { "horaPrevista": "11:10", "novaHora": "11:20" } ] }
  ] }
```

### 5.2 Evento – tópico `pmpu.incidentes`
```json
{
  "esquema": "EventoIncidente",
  "versao": 1,
  "eventId": "6b1f0a52-8c3e-4c7e-9a51-2f0d7a1b9c11",
  "acao": "CRIADO",
  "incidenteId": "INC-3F9A12BC",
  "linhaId": "L1",
  "sentido": "IDA",
  "posteId": "POSTE-BRG-02",
  "posteFimId": "POSTE-GMR-03",
  "tipo": "CORTE_VIA",
  "atrasoMin": 10,
  "descricao": "Obras na EN101",
  "ambito": "PERIODO",
  "partida": null,
  "autocarro": null,
  "inicio": 1797501600000,
  "fim": 1797505200000,
  "tecnico": "tecnico.braga",
  "municipio": "Braga",
  "criadoEm": 1797501620000
}
```
`acao` ∈ `CRIADO`, `ENCERRADO`. O evento leva o local e o âmbito **já resolvidos** (`inicio`/`fim` em ms, também
na viagem: partida e chegada ao fim da linha + atraso), para a R2 calcular o impacto sem ir à tabela `incidentes`.

### 5.3 Saída – tópico `pmpu.postes.avisos` e evento SSE `aviso` no ecrã
Um aviso por **paragem afetada** (as paragens sem alteração não recebem nada). Exemplo: atraso de 15 min na viagem
das 10:00 (autocarro AA-11-BG), registado às 10:05, a partir de Caldas das Taipas – aviso para Azurém
(`fim` = chegada ao Toural, 10:40, + 15 min = 10:55):
```json
{
  "esquema": "AvisoPoste",
  "versao": 1,
  "avisoId": "6b1f0a52-8c3e-4c7e-9a51-2f0d7a1b9c11:POSTE-GMR-02",
  "eventId": "6b1f0a52-8c3e-4c7e-9a51-2f0d7a1b9c11",
  "posteId": "POSTE-GMR-02",
  "incidenteId": "INC-7C21D0AA",
  "linhaId": "L1",
  "sentido": "IDA",
  "destino": "Guimarães – Toural",
  "acao": "CRIADO",
  "tipo": "ATRASO",
  "efeito": "ATRASADO",
  "mensagem": "Linha L1 → Guimarães – Toural: o autocarro das 10:34 tem um atraso de 15 min devido a ocorrência em Guimarães – Caldas das Taipas.",
  "atrasoMin": 15,
  "ambito": "VIAGEM",
  "partida": "10:00",
  "autocarro": "AA-11-BG",
  "inicio": 1797501600000,
  "fim": 1797504900000,
  "passagens": [ { "horaPrevista": "10:34", "novaHora": "10:49" } ],
  "criadoEm": 1797501900000,
  "geradoEm": 1797501900184
}
```
- `efeito` ∈ `ATRASADO` (nova hora = prevista + `atrasoMin`), `SEM_SERVICO` (`novaHora` = `null`), `AVISO` (só mensagem,
  horas iguais), `NORMALIZADO` (quando `acao` = `ENCERRADO`; `passagens` vazia).
- `passagens`: **só as passagens afetadas** nesta paragem que ainda não aconteceram – na viagem, uma; no período, as das
  viagens que passam no local dentro do intervalo. O ecrã risca exatamente estas (compara linha, sentido e `horaPrevista`)
  e deixa as outras como estão. Uma passagem atrasada que já devia ter passado mas ainda não passou (prevista 10:34,
  agora 10:40, nova hora 10:49) continua no ecrã.
- Na viagem a mensagem fala do "autocarro das HH:MM" (a hora prevista nesta paragem); no período termina com
  "Até às HH:MM." ou "Das HH:MM às HH:MM.".
- Ao criar, uma paragem cuja passagem afetada já aconteceu não recebe aviso.

Ao ligar (ou religar), o ecrã recebe primeiro um evento SSE `estado` com a **lista** de avisos dos imprevistos ativos
que o afetam, **recalculados nesse momento**.

### 5.4 Erro – tópico `pmpu.erros` (Dead Letter Channel)
```json
{
  "esquema": "MensagemRejeitada",
  "versao": 1,
  "erro": "MENSAGEM_REJEITADA",
  "motivo": "Linha desconhecida: L9",
  "componente": "(P4) Imprevistos e Postes {O3.2.1.c}",
  "rotaOrigem": "R2-gerar-avisos",
  "eventId": "0c4e…",
  "mensagemOriginal": "{\"esquema\":\"EventoIncidente\",\"versao\":1,\"eventId\":\"0c4e…\",\"acao\":\"CRIADO\",\"linhaId\":\"L9\", …}",
  "timestamp": 1797502801500
}
```
| Campo | Conteúdo |
|---|---|
| `motivo` | a mensagem da exceção (ex.: `Linha desconhecida: L9`, `Versão não suportada do esquema EventoIncidente: 2 (suportadas: [1]).`) |
| `componente` | componente do deployment onde falhou: `(P4) Imprevistos e Postes {O3.2.1.c}` (R1, R2) ou `Painel Digital e Heartbeat {O3.2.2.i}` (R3) |
| `rotaOrigem` | rota Camel onde falhou |
| `eventId` | `eventId` da mensagem original, se for JSON com esse campo (senão `null`) |
| `mensagemOriginal` | a mensagem tal como chegou (o Dead Letter Channel usa `useOriginalMessage`) |
| `timestamp` | instante (ms) em que foi rejeitada |

### 5.5 Auditoria – tópico `pmpu.auditoria`
```json
{
  "esquema": "EventoAuditoria",
  "versao": 1,
  "acao": "ACESSO_NEGADO",
  "autor": "tecnico.barcelos",
  "municipio": "Barcelos",
  "alvo": "L1",
  "resultado": "NEGADO",
  "detalhes": "A linha L1 serve [Braga, Guimarães], não Barcelos",
  "timestamp": 1797502210000
}
```
Ações registadas: `INCIDENTE_REGISTADO`, `INCIDENTE_ENCERRADO`, `ACESSO_NEGADO`, `AVISOS_GERADOS`, `DLQ_ERRO`.
Os registos ficam na tabela `auditoria` (`GET /api/auditoria`). O encerramento automático fica como `INCIDENTE_ENCERRADO` com `"autor": "sistema"` e `"detalhes": "INC-… automático (fim do período)"`
(ou `(fim da viagem)`).

### 5.6 Posição de autocarro – tópico `pmpu.autocarros.posicoes` e evento SSE `posicao`
Publicada periodicamente pela rota S1 (por defeito a cada 15 s para cumprir o RNF03; ajustável para 3 s em modo demo em
`pmpu.simulador.intervalo-ms`) e recalculada imediatamente pela rota S3 quando chega um evento a `pmpu.incidentes`.
```json
{
  "esquema": "PosicaoAutocarro",
  "versao": 1,
  "autocarroId": "AA-11-BG",
  "linhaId": "L1",
  "sentido": "IDA",
  "destino": "Guimarães – Toural",
  "partida": "10:00",
  "latitude": 41.5608,
  "longitude": -8.3965,
  "progresso": 0.25,
  "velocidadeKmh": 34.8,
  "proximaParagemId": "POSTE-GMR-03",
  "proximaParagemNome": "Guimarães – Caldas das Taipas",
  "atrasoMinutos": 15,
  "estado": "ATRASADO",
  "incidenteId": "INC-7C21D0AA",
  "detalheEstado": "Atraso de 15 min em Guimarães – Caldas das Taipas",
  "fonteCalculo": "SIMULADA",
  "timestamp": 1797503100000
}
```
- `estado` ∈ `NORMAL` (marcador verde), `ATRASADO` (marcador amarelo/âmbar: `ATRASO` ou `DESVIO`), `SUPRIMIDO` (marcador vermelho: `CORTE_VIA` ou `PARAGEM_SUPRIMIDA`).
- `fonteCalculo` ∈ `SIMULADA` (`PosicaoSimuladaStrategy`), `GPS_REAL` (`PosicaoGpsRealStrategy`).
- `progresso` ∈ `[0.0, 1.0]` ao longo do percurso do sentido. O atraso só conta a partir do local do imprevisto (a mesma regra do `GeradorAvisos`): até à paragem anterior ao local o autocarro anda à hora prevista; o troço que chega ao local é feito mais devagar e, daí em diante, segue com `atrasoMinutos` de atraso.
- Ao abrir o SSE `GET /api/simulador/stream`, o mapa recebe primeiro um evento `estado` com a lista completa em cache e depois eventos `posicao` individuais a cada atualização.

## 6. Mensagens repetidas, atrasadas e fora de ordem

| Situação | O que acontece | Onde |
|---|---|---|
| **Repetida** (o mesmo evento chega 2×) | Ignorada: cada evento tem `eventId` único; a R2 usa o EIP **Idempotent Consumer**; o ecrã guarda os `avisoId` já mostrados | `IncidentesRoutes` (R2), `EcraPoste`, `poste.html` |
| **Fora de ordem** | A chave do Kafka garante ordem: mesma linha → mesma partição (`pmpu.incidentes`), mesmo poste → mesma partição (`pmpu.postes.avisos`). Cada partição é lida por um só dos 3 consumidores da R2 (secção 3.2). Assim um `ENCERRADO` nunca passa à frente do `CRIADO` | R1, R2 |
| **Atrasada** | O ecrã compara `criadoEm`: um aviso mais antigo do que o que já está no ecrã para o mesmo imprevisto é ignorado | `poste.html` |
| **Poste offline** | A notificação a esse ecrã falha e ele é removido da `CentralAvisos`; os outros continuam (RNF11). Ao religar, recebe o evento `estado` com os imprevistos ativos (não perde nada) | `CentralAvisos`, `EcraPoste`, `PosteController` |
| **Mensagem inválida** (local inválido, esquema desconhecido, versão não suportada, JSON partido) | 2 novas tentativas; depois vai para `pmpu.erros` (Dead Letter Channel) e fica registada na auditoria | `ValidadorEsquema`, `IncidentesRoutes`, `AuditoriaRoutes` (E2) |

## 7. Persistência (o que se guarda)

### 7.1 Tabelas

PostgreSQL (`pmpu`), tabelas criadas pelo Hibernate (`ddl-auto: update`) a partir das entidades JPA.

| Tabela | Objeto 4SRS | Colunas principais | Conteúdo |
|---|---|---|---|
| `linhas` | {O2.1.1.d}* | `id`, `nome` | 6 linhas |
| `postes` | {O2.1.1.d}* | `id`, `nome`, `municipio`, `latitude`, `longitude` | 13 paragens, cada uma com o seu poste e coordenadas reais WGS84 do Minho; o concelho decide o RBAC |
| `linha_paragem` | {O2.1.1.d}* | `linha_id`, `sentido`, `ordem`, `poste_id`, `minutos_desde_partida` | Percurso de cada linha nos dois sentidos (único por linha+sentido+ordem) |
| `partidas` | {O2.1.1.d}* | `linha_id`, `sentido`, `hora_partida` | Horas de partida da 1.ª paragem, de 30 em 30 min |
| `tecnicos` | {O6.1.1.d} | `username`, `municipio` | Um técnico por concelho (a jurisdição do RBAC) |
| `autocarros` | {O2.1.1.d}* | `matricula`, `linha_id`, `operador` | Frota por linha: no âmbito "viagem" o técnico escolhe um autocarro da linha |
| `incidentes` | {O3.2.1.d} | `id`, `linha_id`, `sentido`, `poste_id`, `poste_fim_id`, `tipo`, `atraso_min`, `descricao`, **`ambito`**, **`partida`**, **`autocarro`**, **`inicio`**, **`fim`**, `tecnico`, `municipio`, `ativo`, `criado_em`, `encerrado_em` | Imprevistos (ativos e encerrados) – é daqui que vem o estado enviado aos ecrãs que religam. `inicio`/`fim` em ms; quando `fim` passa, o `EncerramentoAutomatico` (de 15 em 15 s) encerra-o |
| `auditoria` | {O6.2.d} | `acao`, `autor`, `municipio`, `alvo`, `resultado`, `detalhes`, `timestamp` | Registo só de acrescentar (nunca se altera) de todas as operações |

\* No sistema real, a rede viria do catálogo GTFS validado no MAP ({O2.1.1.d}).

**Hora de passagem** numa paragem = `partidas.hora_partida` + `linha_paragem.minutos_desde_partida`.

**Carregamento inicial:** o `CarregadorRede` lê `src/main/resources/rede.json` ao arrancar e enche **só as tabelas que
estiverem vazias**. O ficheiro descreve o sentido IDA; a VOLTA é o mesmo percurso ao contrário
(`minutos = total − minutos da IDA`). As partidas são geradas de 30 em 30 min a partir da hora indicada, durante todo
o dia (para a demo funcionar a qualquer hora). Depois do primeiro arranque, a fonte de verdade é a base de dados:
para voltar ao `rede.json`, apagar os dados (`docker compose down -v`).

Rede de demonstração (operadores e matrículas fictícios):

| Linha | Percurso (IDA) | Concelhos |
|---|---|---|
| L1 | Braga – Central → Braga – Gualtar → Guimarães – Caldas das Taipas → Guimarães – Azurém → Guimarães – Toural | Braga, Guimarães |
| L2 | Braga – Central → Braga – Real → Barcelos – Centro | Braga, Barcelos |
| L3 | Viana – Estação → Viana – Darque → Barcelos – Barcelinhos → Barcelos – Centro | Viana do Castelo, Barcelos |
| L4 | Barcelos – Centro → Barcelos – Barcelinhos → Famalicão – Estação | Barcelos, V. N. Famalicão |
| L5 | Guimarães – Toural → Famalicão – Riba de Ave → Famalicão – Estação | Guimarães, V. N. Famalicão |
| L6 | Braga – Central → Braga – Ferreiros → Famalicão – Estação | Braga, V. N. Famalicão |

### 7.2 Dono e retenção de cada dado

**Dono** = o único componente que escreve o dado (os outros só leem). Os tópicos Kafka são canais: a cópia
permanente fica sempre numa tabela, por isso a retenção dos tópicos é curta.

| Dado | Onde | Dono (escreve) | Quem lê | Quanto tempo se guarda |
|---|---|---|---|---|
| Rede: `linhas`, `postes`, `linha_paragem`, `partidas`, `autocarros` | PostgreSQL | `CarregadorRede`, só no 1.º arranque (no sistema real: P2, catálogo do MAP {O2.1.1.d}) | `RedeService` (P4, P7, Painel, Poste) | Enquanto o horário estiver em vigor; no protótipo, até `docker compose down -v` |
| `tecnicos` | PostgreSQL | `CarregadorRede` (no sistema real: P7, gestão de contas {O6.1.1.c}) | `RbacProtectionProxy` (P7) | Enquanto a conta existir |
| `incidentes` | PostgreSQL | (P4) `IncidenteServiceImpl` (registar/encerrar) e `EncerramentoAutomatico` | P4, `PosteController` (estado ao religar), Painel | Ativo até ao `fim` (fim da viagem ou do período, no máximo 12 h); depois fica como histórico. Não se apaga no protótipo (em produção: histórico de 2 anos, para relatórios de qualidade de serviço – proposta) |
| `auditoria` | PostgreSQL | (P7) rota A2 – único escritor | `GET /api/auditoria` (Painel) | Para sempre: só se acrescenta, nunca se altera nem apaga (RNF10) |
| `pmpu.incidentes` | Kafka | R1 (P4) | R2 | **7 dias** – permite voltar a processar os eventos se a R2 estiver parada; a fonte de verdade é a tabela `incidentes` |
| `pmpu.postes.avisos` | Kafka | R2 | R3 | **1 dia** – um aviso só vale enquanto o imprevisto está ativo (≤ 12 h); um ecrã que religa não lê o tópico, recebe o estado recalculado a partir da tabela |
| `pmpu.autocarros.posicoes` | Kafka | S1 e S3 (P3) | S2 | **1 dia** – telemetria efémera de posições; o estado atual fica na `CachePosicoes` em memória e é recalculado no ciclo seguinte |
| `pmpu.auditoria` | Kafka | A1 (`AuditoriaService`), Wire Tap da R2, E2 | A2 | **7 dias** – é só o caminho até à tabela `auditoria`, que guarda tudo |
| `pmpu.erros` | Kafka | Dead Letter Channel (E1) das rotas R1–R3 | E2 | **30 dias** – tempo para analisar as mensagens rejeitadas (o resumo fica na auditoria) |
| Última posição por autocarro | memória (`CachePosicoes`) | S2 (P3) | `SimuladorController` (Painel) | Enquanto a aplicação estiver a correr (substituída a cada ciclo de simulação) |
| Ecrãs ligados (observadores) | memória (`CentralAvisos`) | `PosteController` | `CentralAvisos` | Enquanto a ligação SSE estiver aberta |
| `eventId` já processados | memória (Idempotent Consumer da R2) | R2 | R2 | Os últimos 1000; perdem-se ao reiniciar (o Kafka guarda o *offset* do grupo, por isso os eventos antigos não voltam a ser lidos) |
| `avisoId` já mostrados | memória (`EcraPoste`, `poste.html`) | Painel Digital | Painel Digital | Os últimos 200 por ecrã, enquanto a página estiver aberta |
| Tempos de entrega (RNF02) | memória (`MedidorLatencia`) | `MedidorLatencia` | Painel | Desde o arranque da aplicação |

## 8. Design pattern

**Obrigatório: Observer (behavioral)**
- **Subject:** `CentralAvisos` – mantém os observadores por poste e notifica-os.
- **Observer:** interface `ObservadorAvisos`.
- **ConcreteObservers:** `EcraPoste` (mostra o aviso no ecrã da paragem) e `MedidorLatencia` (mede o RNF02).
- **Porquê:** um imprevisto tem de chegar a vários postes, que reagem cada um à sua maneira, e o número de postes muda
  (ligam e desligam). Com o Observer, a origem do aviso não conhece os postes, e acrescentou-se o `MedidorLatencia`
  sem mexer no resto do código.

**Complementar: Protection Proxy (structural)** – `RbacProtectionProxy` à frente de `IncidenteServiceImpl`,
que verifica a jurisdição antes de deixar registar o imprevisto.

**Complementar (P3): Strategy (behavioral)** – cálculo da posição dos autocarros desacoplado da fonte de dados:
- **Context:** `SimuladorService` – seleciona a estratégia configurada (`pmpu.simulador.estrategia`) e permite trocá-la em tempo de execução.
- **Strategy:** interface `CalculadorPosicaoStrategy`.
- **ConcreteStrategies:** `PosicaoSimuladaStrategy` (interpolação linear entre as paragens da linha com base nas partidas da BD e nos imprevistos ativos) e `PosicaoGpsRealStrategy` (preparada para extensibilidade futura com telemetria GPS real de unidades embarcadas).
- **Porquê:** permite demonstrar o mapa em tempo real no protótipo académico sem frota física ligada e evoluir para GPS real sem alterar o serviço, as rotas Camel nem o mapa do Painel Técnico.

Diagramas: Observer em `06-poste-classes`, Protection Proxy em `02-p7-rbac-auditoria-classes`, Strategy em `08-p3-simulador-classes` (`docs/diagramas/`).

**EIP (Camel):** Message Channel, Message Translator, Idempotent Consumer, Splitter, Wire Tap, Dead Letter Channel.

## 9. Endpoints

| Método | Caminho | Para quê |
|---|---|---|
| GET | `/api/rede` | Linhas (com concelhos, dois sentidos, paragens por ordem e partidas), postes, técnicos e autocarros |
| GET | `/api/rede/postes/{posteId}` | Um poste e os serviços (linha + sentido) que lá param, com as horas de passagem |
| POST | `/api/incidentes/previsao` | Pré-visualização: o que cada paragem vai mostrar (não grava) |
| POST | `/api/incidentes` | Registar imprevisto |
| POST | `/api/incidentes/{id}/encerrar` | Encerrar imprevisto |
| GET | `/api/incidentes/ativos` | Imprevistos ativos |
| GET (SSE) | `/api/postes/{posteId}/stream` | Ligação do ecrã do poste |
| GET | `/api/postes/ligados` | Ecrãs ligados por poste |
| GET | `/api/postes/avisos` | Avisos que cada poste está a mostrar agora (painel do técnico) |
| GET | `/api/metricas/latencia` | Tempos de entrega (RNF02) |
| GET | `/api/auditoria` | Últimos registos de auditoria |
| GET | `/api/simulador/posicoes` | Última posição conhecida de cada autocarro em circulação (P3) |
| GET (SSE) | `/api/simulador/stream` | Fluxo em tempo real de posições (`estado` inicial + `posicao` + `ping`) para o mapa do Painel |
| POST | `/api/teste/carga?porSegundo=N&segundos=S` | **Só para testes** (com `pmpu.carga.ativo=true`): publica N imprevistos/s em `pmpu.incidentes` (secção 3.2) |

## 10. Guião da demo (ajustável)

Ecrãs a abrir (um por PC), todos na **linha L1** ou perto dela, para se ver o "antes" e o "depois" do local:

| PC | Poste | Porquê |
|---|---|---|
| 1 | `POSTE-BRG-02` (Braga – Gualtar) | antes do local → não muda |
| 2 | `POSTE-GMR-03` (Caldas das Taipas) | é o local → muda |
| 3 | `POSTE-GMR-02` (Azurém) | depois do local → muda |
| 4 | `POSTE-BCL-01` (Barcelos – Centro) | outra linha → não muda |

0. **Preparação:** `scripts/limpar-demo.ps1` (demo a zeros) e, em cada poste, carregar em "Ativar som".
1. **Estado inicial:** cada ecrã mostra as próximas passagens (linha, destino, hora prevista) da sua paragem.
   Quando chega um aviso, o poste toca um sinal, lê o aviso em voz alta e anima as passagens afetadas
   (hora riscada → nova hora); ao encerrar, as passagens que voltam ao normal piscam a verde.
2. **Atraso numa viagem:** `tecnico.braga` escolhe L1 → "→ Guimarães – Toural" → Atraso → Caldas das Taipas →
   "Uma viagem" (a próxima a passar em Taipas, autocarro AA-11-BG) → 15 min. A pré-visualização mostra Central e
   Gualtar sem alteração e, em Taipas, Azurém e Toural, **só a passagem dessa viagem** com `hora → hora+15`.
   Registar → em < 10 s só essa linha fica riscada em Taipas e Azurém; a viagem seguinte continua "A horas".
3. **Corte de via num período:** Corte de via de Gualtar até Caldas das Taipas, "Um período" de agora a +1 h, +10 min.
   Gualtar e Taipas mostram "SEM SERVIÇO" nas passagens dessa hora; Azurém mostra +10 nas mesmas viagens;
   as passagens depois do período ficam normais.
4. **RBAC:** trocar a sessão para `tecnico.barcelos` e tentar registar na L1 → 403 ACESSO_NEGADO, nenhum ecrã muda;
   aparece "Acesso negado" no registo de atividade. (`tecnico.barcelos` pode alterar a L2, L3 e L4.)
5. **Falha:** desligar o Wi-Fi do PC de Azurém, registar um novo imprevisto na L1 → Taipas atualiza;
   Azurém recebe o aviso (recalculado) quando volta a ligar.
   **Poste avariado + QR code:** com o Wi-Fi de Azurém ainda desligado, o professor lê com o telemóvel o QR colado
   nesse PC (autocolante impresso a partir de `qr.html`) e passa a ver o poste de Azurém no telemóvel.
   Registar outro imprevisto → o telemóvel recebe o aviso ao mesmo tempo que os outros ecrãs (RNF11: a avaria do
   ecrã não deixa os passageiros sem informação).
6. **Fim automático:** registar um período curto (início agora, fim daqui a 2 min) → quando o período acaba, o imprevisto
   encerra-se sozinho (registo: "encerrado automaticamente (fim do período)") e os ecrãs voltam ao normal.
7. **Fim manual:** encerrar os restantes imprevistos → os ecrãs voltam ao horário normal.
8. **Bastidores:** Kafka UI (http://localhost:8090), tópico `pmpu.postes.avisos`: um aviso por paragem afetada, com
   `esquema`/`versao`, `ambito`, `efeito` e só as `passagens` afetadas; `/api/auditoria` com os registos. No log da
   aplicação, procurar o `eventId` do imprevisto: R1 → R2 (com a partição e o consumidor) → R3, uma linha por poste.
9. **Mensagem inválida:** na Kafka UI, tópico `pmpu.incidentes` → "Produce Message", com chave `L9` e um
   `EventoIncidente` com `"linhaId": "L9"` (ou `"versao": 2`) → depois das 2 novas tentativas aparece em `pmpu.erros`
   uma `MensagemRejeitada` com o motivo, e no registo de atividade do painel "Erro no processamento". Nenhum ecrã muda.
   Exemplo de valor:
   `{"esquema":"EventoIncidente","versao":1,"eventId":"teste-l9-1","acao":"CRIADO","incidenteId":"INC-TESTE","linhaId":"L9","sentido":"IDA","posteId":"POSTE-GMR-03","tipo":"ATRASO","atrasoMin":5,"ambito":"PERIODO","inicio":0,"fim":0,"criadoEm":0}`
