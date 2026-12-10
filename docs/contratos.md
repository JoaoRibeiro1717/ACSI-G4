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

| Componente (deployment) | Objeto 4SRS | Classes no código | Diagramas a fazer (caixa negra) |
|---|---|---|---|
| Posto de Trabalho Autárquico – Painel Técnico | {O3.2.1.i} | `painel.html`, `IncidenteController` | Classes + Sequência |
| P7 Admin / RBAC | {O6.1.1.c} | `RbacProtectionProxy`, `RedeService` | Classes + Sequência |
| P4 Imprevistos e Postes | {O3.2.1.c}, {O3.2.1.d} | `IncidenteServiceImpl`, `Incidente`, `IncidenteRepository`, `GeradorAvisos`, `Ocorrencia`, `IncidentesRoutes` | Classes + Atividade (regra do impacto) |
| Broker Kafka (Data & Event Tier) | pipes (DC02) | tópicos `pmpu.*` | (tabela de tópicos, secção 4) |
| Base de dados (PostgreSQL) | {O3.2.1.d}, {O6.2.d} | rede (`linhas`, `postes`, `linha_paragem`, `partidas`, `tecnicos`, `autocarros`) + `incidentes`, `auditoria`; `RedeService`, `CarregadorRede` | (modelo de dados, secção 7) |
| Poste Informativo (IoT) | {O3.2.2.i} | `CentralAvisos`, `EcraPoste`, `PosteController`, `poste.html` | Classes (Observer) + Sequência |
| P7 Auditoria | {O6.2.c}, {O6.2.d} | `AuditoriaService`, `AuditoriaRoutes`, `RegistoAuditoria` | Classes + Sequência |

**Ficam de fora:** P1 (planeamento/mapa), P2 (MAP/NAP), P3 (simulador – opcional), P5 (tarifário), P6 (procura), App do passageiro, MAP e NAP.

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
     ▶ R2 (Camel): valida → ignora repetidos → calcula o efeito em cada paragem do percurso e gera
                   1 aviso por poste afetado (Splitter) ──▶ [pmpu.postes.avisos, chave=posteId]
     ▶ R3 (Camel) ▶ CentralAvisos.notificar()  (Observer)
     ▶ EcraPoste (um por browser ligado) ──SSE──▶ poste.html
Erros (2 tentativas falhadas) ──▶ [pmpu.erros] (Dead Letter Channel)
Auditoria (todas as operações) ──▶ [pmpu.auditoria] ──▶ tabela "auditoria"
```

## 4. Tópicos Kafka

| Tópico | Chave | Produtor | Consumidor | Conteúdo |
|---|---|---|---|---|
| `pmpu.incidentes` | `linhaId` | R1 (`IncidenteServiceImpl`) | R2 | `EventoIncidente` |
| `pmpu.postes.avisos` | `posteId` | R2 | R3 → `CentralAvisos` | `AvisoPoste` |
| `pmpu.auditoria` | – | todos (via `AuditoriaService`) | A2 → tabela `auditoria` | `EventoAuditoria` |
| `pmpu.erros` | – | Dead Letter Channel | E2 → auditoria | mensagem de erro |

## 5. Mensagens (JSON)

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
  "inicio": 1765965600000,
  "fim": 1765969200000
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
  "ambito": "PERIODO", "partida": null, "autocarro": null, "inicio": 1765965600000, "fim": 1765969200000,
  "tecnico": "tecnico.braga", "municipio": "Braga", "ativo": true, "criadoEm": 1765965480000, "encerradoEm": null }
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
(que viagem, de que dia; que período). Usa o mesmo cálculo da rota R2.
```json
{ "linhaId": "L1", "sentido": "IDA", "destino": "Guimarães – Toural", "atrasoMin": 10,
  "ambito": "PERIODO", "partida": null, "autocarro": null, "inicio": 1765965600000, "fim": 1765969200000,
  "paragens": [
    { "posteId": "POSTE-BRG-01", "nome": "Braga – Central", "ordem": 1, "efeito": "SEM_ALTERACAO",
      "mensagem": null, "passagens": [] },
    { "posteId": "POSTE-BRG-02", "nome": "Braga – Gualtar", "ordem": 2, "efeito": "SEM_SERVICO",
      "mensagem": "Linha L1 → Guimarães – Toural: sem serviço nesta paragem (corte de via entre Braga – Gualtar e Guimarães – Caldas das Taipas). Até às 11:00. Obras na EN101",
      "passagens": [ { "horaPrevista": "10:10", "novaHora": null }, { "horaPrevista": "10:40", "novaHora": null } ] },
    { "posteId": "POSTE-GMR-02", "nome": "Guimarães – Azurém", "ordem": 4, "efeito": "ATRASADO",
      "mensagem": "Linha L1 → Guimarães – Toural: atraso de 10 min devido ao corte de via entre … Até às 11:00. Obras na EN101",
      "passagens": [ { "horaPrevista": "10:34", "novaHora": "10:44" }, { "horaPrevista": "11:04", "novaHora": "11:14" } ] }
  ] }
```

### 5.2 Evento – tópico `pmpu.incidentes`
```json
{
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
  "inicio": 1765965600000,
  "fim": 1765969200000,
  "tecnico": "tecnico.braga",
  "municipio": "Braga",
  "criadoEm": 1765965480000
}
```
`acao` ∈ `CRIADO`, `ENCERRADO`. O evento leva o local e o âmbito **já resolvidos** (`inicio`/`fim` em ms, também
na viagem: partida e chegada ao fim da linha + atraso), para a R2 calcular o impacto sem ir à tabela `incidentes`.

### 5.3 Saída – tópico `pmpu.postes.avisos` e evento SSE `aviso` no ecrã
Um aviso por **paragem afetada** (as paragens sem alteração não recebem nada). Exemplo: atraso de 15 min na viagem
das 10:00, a partir de Caldas das Taipas – aviso para Azurém:
```json
{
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
  "inicio": 1765965600000,
  "fim": 1765968900000,
  "passagens": [ { "horaPrevista": "10:34", "novaHora": "10:49" } ],
  "criadoEm": 1765965720000,
  "geradoEm": 1765965720042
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
  "erro": "MENSAGEM_REJEITADA",
  "motivo": "Linha desconhecida no evento: L99",
  "rotaOrigem": "R2-gerar-avisos",
  "mensagemOriginal": "{\"eventId\":\"...\",\"linhaId\":\"L99\", ...}",
  "timestamp": 1765372801000
}
```

### 5.5 Auditoria – tópico `pmpu.auditoria`
```json
{
  "acao": "ACESSO_NEGADO",
  "autor": "tecnico.barcelos",
  "municipio": "Barcelos",
  "alvo": "L1",
  "resultado": "NEGADO",
  "detalhes": "A linha L1 serve [Braga, Guimarães], não Barcelos",
  "timestamp": 1765372801500
}
```
Ações registadas: `INCIDENTE_REGISTADO`, `INCIDENTE_ENCERRADO`, `ACESSO_NEGADO`, `AVISOS_GERADOS`, `DLQ_ERRO`.
O encerramento automático fica como `INCIDENTE_ENCERRADO` com `"autor": "sistema"` e `"detalhes": "INC-… automático (fim do período)"`
(ou `(fim da viagem)`).

## 6. Mensagens repetidas, atrasadas e fora de ordem

| Situação | O que acontece | Onde |
|---|---|---|
| **Repetida** (o mesmo evento chega 2×) | Ignorada: cada evento tem `eventId` único; a R2 usa o EIP **Idempotent Consumer**; o ecrã guarda os `avisoId` já mostrados | `IncidentesRoutes` (R2), `EcraPoste`, `poste.html` |
| **Fora de ordem** | A chave do Kafka garante ordem: mesma linha → mesma partição (`pmpu.incidentes`), mesmo poste → mesma partição (`pmpu.postes.avisos`). Assim um `ENCERRADO` nunca passa à frente do `CRIADO` | R1, R2 |
| **Atrasada** | O ecrã compara `criadoEm`: um aviso mais antigo do que o que já está no ecrã para o mesmo imprevisto é ignorado | `poste.html` |
| **Poste offline** | A notificação a esse ecrã falha e ele é removido da `CentralAvisos`; os outros continuam (RNF11). Ao religar, recebe o evento `estado` com os imprevistos ativos (não perde nada) | `CentralAvisos`, `EcraPoste`, `PosteController` |
| **Mensagem inválida** | 2 tentativas; depois vai para `pmpu.erros` (Dead Letter Channel) e fica registada na auditoria | `IncidentesRoutes`, `AuditoriaRoutes` |

## 7. Persistência (o que se guarda)

PostgreSQL (`pmpu`), tabelas criadas pelo Hibernate (`ddl-auto: update`) a partir das entidades JPA.

| Tabela | Objeto 4SRS | Colunas principais | Conteúdo |
|---|---|---|---|
| `linhas` | {O2.1.1.d}* | `id`, `nome` | 6 linhas |
| `postes` | {O3.2.2.i} | `id`, `nome`, `municipio` | 13 paragens, cada uma com o seu poste; o concelho decide o RBAC |
| `linha_paragem` | {O2.1.1.d}* | `linha_id`, `sentido`, `ordem`, `poste_id`, `minutos_desde_partida` | Percurso de cada linha nos dois sentidos (único por linha+sentido+ordem) |
| `partidas` | {O2.1.1.d}* | `linha_id`, `sentido`, `hora_partida` | Horas de partida da 1.ª paragem, de 30 em 30 min |
| `tecnicos` | {O6.1.1.c} | `username`, `municipio` | Um técnico por concelho |
| `autocarros` | – | `matricula`, `linha_id`, `operador` | Frota por linha (fica pronta para o simulador P3; ainda não entra no cenário) |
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

## 10. Guião da demo (ajustável)

Ecrãs a abrir (um por PC), todos na **linha L1** ou perto dela, para se ver o "antes" e o "depois" do local:

| PC | Poste | Porquê |
|---|---|---|
| 1 | `POSTE-BRG-02` (Braga – Gualtar) | antes do local → não muda |
| 2 | `POSTE-GMR-03` (Caldas das Taipas) | é o local → muda |
| 3 | `POSTE-GMR-02` (Azurém) | depois do local → muda |
| 4 | `POSTE-BCL-01` (Barcelos – Centro) | outra linha → não muda |

1. **Estado inicial:** cada ecrã mostra as próximas passagens (linha, destino, hora prevista) da sua paragem.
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
6. **Fim automático:** registar um período curto (início agora, fim daqui a 2 min) → quando o período acaba, o imprevisto
   encerra-se sozinho (registo: "encerrado automaticamente (fim do período)") e os ecrãs voltam ao normal.
7. **Fim manual:** encerrar os restantes imprevistos → os ecrãs voltam ao horário normal.
8. **Bastidores:** Kafka UI (http://localhost:8090), tópico `pmpu.postes.avisos`: um aviso por paragem afetada, com
   `ambito`, `efeito` e só as `passagens` afetadas; `/api/auditoria` com os registos.
