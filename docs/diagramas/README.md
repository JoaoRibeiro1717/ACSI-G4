# Diagramas de design do M3 (PlantUML)

Um diagrama de classes e um diagrama de sequência ou de atividade para cada componente do diagrama de deployment
usado no cenário (relatório, Figura 38), mais o modelo de dados. Foram feitos a partir do código atual.
Os títulos e os participantes usam os nomes dos objetos 4SRS do M2.

**Convenções nos diagramas de sequência:**
- seta cheia (`->`): mensagem síncrona;
- seta aberta (`->>`): mensagem assíncrona (canal Camel/Kafka ou evento SSE);
- tracejado (`-->`): resposta.

| Ficheiro | Componente (deployment) | O que mostra |
|---|---|---|
| [01-painel-classes](01-painel-classes.png) | Painel Técnico e Governação {O3.2.1.i} | A página do técnico, o `IncidenteController` e os pedidos e respostas JSON (`PedidoIncidente`, `PedidoEncerrar`, `Previsao`, erro). |
| [01-painel-sequencia](01-painel-sequencia.png) | Painel Técnico e Governação {O3.2.1.i} | O técnico escolhe a linha, o sentido, a paragem e o âmbito, vê a pré-visualização, regista e recebe 201, 403 ou 400. |
| [02-p7-rbac-auditoria-classes](02-p7-rbac-auditoria-classes.png) | (P7) Admin, RBAC e Logs {O6.1.1.c} {O6.2.c} | O padrão Protection Proxy: o `RbacProtectionProxy` (P7) implementa o `IncidenteService` do P4 e delega no `IncidenteServiceImpl`; as classes da auditoria (`AuditoriaService`, `EventoAuditoria`, `AuditoriaController`). |
| [02-p7-rbac-auditoria-sequencia](02-p7-rbac-auditoria-sequencia.png) | (P7) Admin, RBAC e Logs {O6.1.1.c} {O6.2.c} | A verificação da jurisdição, com um fragmento `alt` (permitido ou negado), e a gravação na auditoria pelo tópico `pmpu.auditoria`. |
| [03-p4-imprevistos-classes](03-p4-imprevistos-classes.png) | (P4) Imprevistos e Postes {O3.2.1.c} | O serviço de imprevistos, o `Incidente`, o `GeradorAvisos`, o encerramento automático e os horários e paragens que usam. |
| [03-p4-imprevistos-atividade](03-p4-imprevistos-atividade.png) | (P4) Imprevistos e Postes {O3.2.1.c} | Como se decide o que cada paragem mostra: antes ou depois do local, viagem ou período, e tipo de imprevisto. |
| [04-camel-classes](04-camel-classes.png) | Apache Camel (DC01) | Os três `RouteBuilder`, as 9 rotas (R1–R3, A1–A2, E2, S1–S3), o Dead Letter Channel (E1), o `ValidadorEsquema` e os EIP que usam (as rotas e os EIP são configurados no `configure()`, não são classes Java). As rotas só comunicam por tópicos Kafka. |
| [04-camel-atividade](04-camel-atividade.png) | Apache Camel (DC01) | O percurso de uma mensagem: R1 → R2 (3 consumidores) → validar esquema/versão e local → Idempotent Consumer → Wire Tap (`pmpu.auditoria`) e Splitter → `pmpu.postes.avisos` → R3. Em caso de erro, vai para o Dead Letter Channel (`pmpu.erros`). |
| [05-topicos-classes](05-topicos-classes.png) | Tópicos de Eventos (DC02) | Os 5 tópicos (chave, partições, retenção) e os campos de cada mensagem, com `esquema` e `versao`: `EventoIncidente`, `AvisoPoste`, `EventoAuditoria`, `MensagemRejeitada` e `PosicaoAutocarro`. |
| [05-topicos-sequencia](05-topicos-sequencia.png) | Tópicos de Eventos (DC02) | Quem publica e quem consome cada tópico, com as chaves de partição e os grupos de consumidores. |
| [06-poste-classes](06-poste-classes.png) | Painel Digital e Heartbeat {O3.2.2.i} | O padrão Observer (Subject `CentralAvisos`, Observer `ObservadorAvisos`, ConcreteObservers `EcraPoste` e `MedidorLatencia`), o `PosteController` e a página do poste. |
| [06-poste-sequencia](06-poste-sequencia.png) | Painel Digital e Heartbeat {O3.2.2.i} | O poste liga-se, recebe o estado e os avisos, perde a ligação (heartbeat) e recupera tudo ao religar. |
| [07-modelo-dados](07-modelo-dados.png) | PostGIS «Base Geoespacial» (PostgreSQL) | As 8 tabelas e as relações entre elas, agrupadas pelos objetos de dados do 4SRS (inclui coordenadas `latitude`/`longitude` nos postes). |
| [08-p3-simulador-classes](08-p3-simulador-classes.png) | (P3) Simulador Sintético | O padrão Strategy (`SimuladorService` como Context, `CalculadorPosicaoStrategy`, `PosicaoSimuladaStrategy` e `PosicaoGpsRealStrategy`), a mensagem `PosicaoAutocarro`, a `CachePosicoes` e o `SimuladorController`. |
| [08-p3-simulador-sequencia](08-p3-simulador-sequencia.png) | (P3) Simulador Sintético | Ligação do mapa Leaflet via SSE, ciclo periódico de simulação (timer → S1 → Kafka `pmpu.autocarros.posicoes` → S2 → SSE) e reação imediata a imprevistos (S3). |

## Estilo

Todos os diagramas começam com `set separator none` (para os pontos em `{O3.2.1.i}` não criarem pacotes encaixados),
`skinparam monochrome true` e `skinparam shadowing false`. Os diagramas de classes (01 a 06) e o modelo de dados (07)
usam linhas retas e perpendiculares: `!pragma layout elk` (motor ELK, que já vem no `plantuml.jar`) e
`skinparam linetype ortho`, `nodesep 60` e `ranksep 70`. Também têm `hide circle` (sem os círculos C, I, E e A): as interfaces
têm o estereótipo «interface», as enumerações «enumeration» e as classes abstratas o nome em itálico. Algumas ligações que já se veem nos atributos passaram para
notas, para evitar setas cruzadas. As notas só explicam o que o desenho não mostra.

## Gerar os PNG

É preciso Java (já usado no projeto) e o `plantuml.jar` (https://plantuml.com/download), versão 1.2023 ou mais recente,
por causa do motor ELK. Não é preciso Graphviz. Na pasta do projeto:

```
java -jar plantuml.jar -charset UTF-8 -tpng docs/diagramas/*.puml
```

Os PNG ficam ao lado dos `.puml` e estão no repositório. Depois de mudar o código, atualizar o `.puml` correspondente
e voltar a gerar.
