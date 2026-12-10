# PMPU · M3 – Cenário, componentes e contratos

> Documento de referência do grupo para o M3. Define **o que está fora das "caixas negras"**
> (mensagens, tópicos, endpoints) para que cada um possa trabalhar na sua parte sem bloquear os outros.

## 1. Cenário

**Atualização em tempo real dos ecrãs dos postes das paragens quando há um imprevisto.**

O técnico municipal regista um imprevisto numa linha (atraso, corte de via, desvio, paragem suprimida).
Em **menos de 10 s (RNF02)** os ecrãs das paragens por onde essa linha passa mostram o aviso;
as restantes paragens não mudam. Quando o imprevisto é encerrado, os ecrãs voltam ao normal.

Casos de uso: **UC3.2** (Registar imprevisto e atualizar postes) com apoio de **UC6.1** (permissões por município).
RNF demonstrados: **RNF02** (< 10 s), **RNF09** (jurisdição municipal), **RNF10** (auditoria), **RNF11** (falha de um poste não afeta os outros).

## 2. Componentes (do diagrama de deployment)

| Componente (deployment) | Objeto 4SRS | Classes no código | Diagramas a fazer (caixa negra) |
|---|---|---|---|
| Posto de Trabalho Autárquico – Painel Técnico | {O3.2.1.i} | `painel.html`, `IncidenteController` | Classes + Sequência |
| P7 Admin / RBAC | {O6.1.1.c} | `RbacProtectionProxy`, `RedeService` | Classes + Sequência |
| P4 Imprevistos e Postes | {O3.2.1.c}, {O3.2.1.d} | `IncidenteServiceImpl`, `Incidente`, `IncidenteRepository`, `GeradorAvisos`, `IncidentesRoutes` | Classes + Atividade |
| Broker Kafka (Data & Event Tier) | pipes (DC02) | tópicos `pmpu.*` | (tabela de tópicos, secção 4) |
| Base de dados (PostgreSQL) | {O3.2.1.d}, {O6.2.d} | tabelas `incidentes`, `auditoria` | (modelo de dados) |
| Poste Informativo (IoT) | {O3.2.2.i} | `CentralAvisos`, `EcraPoste`, `PosteController`, `poste.html` | Classes (Observer) + Sequência |
| P7 Auditoria | {O6.2.c}, {O6.2.d} | `AuditoriaService`, `AuditoriaRoutes`, `RegistoAuditoria` | Classes + Sequência |

**Ficam de fora:** P1 (planeamento/mapa), P2 (MAP/NAP), P3 (simulador – opcional), P5 (tarifário), P6 (procura), App do passageiro, MAP e NAP.

**Diferença em relação ao M2 (para a revisão da arquitetura):** no deployment os postes ligam-se por MQTT (4G/5G);
no protótipo cada poste é simulado por um **browser** ligado por **SSE (Server-Sent Events)**. A base de dados é
PostgreSQL simples (o PostGIS fica para produção, para consultas geográficas).

## 3. Fluxo (Pipes and Filters)

```
Painel do técnico ──POST /api/incidentes──▶ IncidenteController
     ▶ RbacProtectionProxy (síncrono: pode mexer nesta linha?)  ── não ──▶ 403 + auditoria ACESSO_NEGADO
     ▶ IncidenteServiceImpl: grava em "incidentes" e responde 201 ao técnico
     ▶ R1 (Camel) ──▶ [pmpu.incidentes, chave=linhaId]
     ▶ R2 (Camel): valida → ignora repetidos → gera 1 aviso por poste afetado (Splitter) ──▶ [pmpu.postes.avisos, chave=posteId]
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
  "tipo": "CORTE_VIA",
  "atrasoMin": 15,
  "descricao": "Obras na Av. da Liberdade"
}
```
`tipo` ∈ `ATRASO`, `CORTE_VIA`, `DESVIO`, `PARAGEM_SUPRIMIDA`.

Resposta **201** (imprevisto gravado):
```json
{ "id": "INC-3F9A12BC", "linhaId": "L1", "tipo": "CORTE_VIA", "atrasoMin": 15,
  "descricao": "Obras na Av. da Liberdade", "tecnico": "tecnico.braga", "municipio": "Braga",
  "ativo": true, "criadoEm": 1765372800000, "encerradoEm": null }
```
Resposta **403** (fora da jurisdição):
```json
{ "erro": "ACESSO_NEGADO", "mensagem": "O técnico tecnico.barcelos (Barcelos) não tem permissão para alterar a linha L3." }
```
Resposta **400** (pedido inválido):
```json
{ "erro": "PEDIDO_INVALIDO", "mensagem": "Linha desconhecida: L99" }
```

Encerrar: `POST /api/incidentes/{id}/encerrar` com `{ "tecnico": "tecnico.braga" }`.

### 5.2 Evento – tópico `pmpu.incidentes`
```json
{
  "eventId": "6b1f0a52-8c3e-4c7e-9a51-2f0d7a1b9c11",
  "acao": "CRIADO",
  "incidenteId": "INC-3F9A12BC",
  "linhaId": "L1",
  "tipo": "CORTE_VIA",
  "atrasoMin": 15,
  "descricao": "Obras na Av. da Liberdade",
  "tecnico": "tecnico.braga",
  "municipio": "Braga",
  "criadoEm": 1765372800000
}
```
`acao` ∈ `CRIADO`, `ENCERRADO`.

### 5.3 Saída – tópico `pmpu.postes.avisos` e evento SSE `aviso` no ecrã
```json
{
  "avisoId": "6b1f0a52-8c3e-4c7e-9a51-2f0d7a1b9c11:POSTE-BRG-01",
  "eventId": "6b1f0a52-8c3e-4c7e-9a51-2f0d7a1b9c11",
  "posteId": "POSTE-BRG-01",
  "incidenteId": "INC-3F9A12BC",
  "linhaId": "L1",
  "acao": "CRIADO",
  "tipo": "CORTE_VIA",
  "mensagem": "Linha L1: corte de via no percurso (atraso de 15 min). Obras na Av. da Liberdade",
  "atrasoMin": 15,
  "criadoEm": 1765372800000,
  "geradoEm": 1765372800042
}
```
Ao ligar (ou religar), o ecrã recebe primeiro um evento SSE `estado` com a **lista** de avisos dos imprevistos ativos nas suas linhas.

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
  "alvo": "L3",
  "resultado": "NEGADO",
  "detalhes": "A linha L3 serve [Guimarães, V. N. Famalicão], não Barcelos",
  "timestamp": 1765372801500
}
```
Ações registadas: `INCIDENTE_REGISTADO`, `INCIDENTE_ENCERRADO`, `ACESSO_NEGADO`, `AVISOS_GERADOS`, `DLQ_ERRO`.

## 6. Mensagens repetidas, atrasadas e fora de ordem

| Situação | O que acontece | Onde |
|---|---|---|
| **Repetida** (o mesmo evento chega 2×) | Ignorada: cada evento tem `eventId` único; a R2 usa o EIP **Idempotent Consumer**; o ecrã guarda os `avisoId` já mostrados | `IncidentesRoutes` (R2), `EcraPoste`, `poste.html` |
| **Fora de ordem** | A chave do Kafka garante ordem: mesma linha → mesma partição (`pmpu.incidentes`), mesmo poste → mesma partição (`pmpu.postes.avisos`). Assim um `ENCERRADO` nunca passa à frente do `CRIADO` | R1, R2 |
| **Atrasada** | O ecrã compara `criadoEm`: um aviso mais antigo do que o que já está no ecrã para o mesmo imprevisto é ignorado | `poste.html` |
| **Poste offline** | A notificação a esse ecrã falha e ele é removido da `CentralAvisos`; os outros continuam (RNF11). Ao religar, recebe o evento `estado` com os imprevistos ativos (não perde nada) | `CentralAvisos`, `EcraPoste`, `PosteController` |
| **Mensagem inválida** | 2 tentativas; depois vai para `pmpu.erros` (Dead Letter Channel) e fica registada na auditoria | `IncidentesRoutes`, `AuditoriaRoutes` |

## 7. Persistência (o que se guarda)

| Tabela | Objeto 4SRS | Conteúdo |
|---|---|---|
| `incidentes` | {O3.2.1.d} | Imprevistos (ativos e encerrados) – é daqui que vem o estado enviado aos ecrãs que religam |
| `auditoria` | {O6.2.d} | Registo só de acrescentar (nunca se altera) de todas as operações |

A rede (linhas, paragens, técnicos) está em `src/main/resources/rede.json`; no sistema real viria do catálogo GTFS do MAP ({O2.1.1.d}).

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
| GET | `/api/rede` | Linhas, postes e técnicos |
| GET | `/api/rede/postes/{posteId}` | Dados de um poste e das suas linhas |
| POST | `/api/incidentes` | Registar imprevisto |
| POST | `/api/incidentes/{id}/encerrar` | Encerrar imprevisto |
| GET | `/api/incidentes/ativos` | Imprevistos ativos |
| GET (SSE) | `/api/postes/{posteId}/stream` | Ligação do ecrã do poste |
| GET | `/api/postes/ligados` | Ecrãs ligados por poste |
| GET | `/api/metricas/latencia` | Tempos de entrega (RNF02) |
| GET | `/api/auditoria` | Últimos registos de auditoria |

## 10. Guião da demo (ajustável)

Rede: **L1** Braga ↔ Guimarães · **L2** Braga ↔ Barcelos · **L3** Guimarães ↔ Famalicão.
Postes: `POSTE-BRG-01` (L1, L2) · `POSTE-GMR-01` (L1, L3) · `POSTE-BCL-01` (L2) · `POSTE-VNF-01` (L3).

1. **Estado inicial:** cada PC mostra a sua paragem, com linhas e tempos diferentes.
2. **Imprevisto:** `tecnico.braga` regista corte de via na L1 (+15 min) → BRG-01 e GMR-01 mostram o aviso em < 10 s; BCL-01 e VNF-01 não mudam.
3. **RBAC:** `tecnico.barcelos` tenta registar na L3 → 403 ACESSO_NEGADO, nenhum ecrã muda.
4. **Falha:** desligar o Wi-Fi do PC de GMR-01, registar novo imprevisto na L1 → BRG-01 atualiza; GMR-01 recebe o aviso quando volta a ligar.
5. **Fim:** encerrar o imprevisto → os ecrãs voltam ao normal.
6. **Bastidores:** mostrar no Kafka UI (http://localhost:8090) as mensagens nos tópicos e em `/api/auditoria` os registos.
