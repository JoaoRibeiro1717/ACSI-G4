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
| [02-p7-rbac-auditoria-classes](02-p7-rbac-auditoria-classes.png) | (P7) Admin, RBAC e Logs {O6.1.1.c} {O6.2.c} | O padrão Protection Proxy (Subject `IncidenteService`, Proxy `RbacProtectionProxy`, RealSubject `IncidenteServiceImpl`) e as classes da auditoria. |
| [02-p7-rbac-auditoria-sequencia](02-p7-rbac-auditoria-sequencia.png) | (P7) Admin, RBAC e Logs {O6.1.1.c} {O6.2.c} | A verificação da jurisdição, com um fragmento `alt` (permitido ou negado), e a gravação na auditoria pelo tópico `pmpu.auditoria`. |
| [03-p4-imprevistos-classes](03-p4-imprevistos-classes.png) | (P4) Imprevistos e Postes {O3.2.1.c} | O serviço de imprevistos, o `Incidente`, o `GeradorAvisos`, o encerramento automático e os horários e paragens que usam. |
| [03-p4-imprevistos-atividade](03-p4-imprevistos-atividade.png) | (P4) Imprevistos e Postes {O3.2.1.c} | Como se decide o que cada paragem mostra: antes ou depois do local, viagem ou período, e tipo de imprevisto. |
| [04-camel-classes](04-camel-classes.png) | Apache Camel (DC01) | Os dois `RouteBuilder`, as 8 rotas (R1–R3, A1–A3, E1–E2) e os EIP que usam. |
| [04-camel-atividade](04-camel-atividade.png) | Apache Camel (DC01) | O percurso de uma mensagem: R1 → validar → Idempotent Consumer → Splitter → `pmpu.postes.avisos` → R3. Em caso de erro, vai para o Dead Letter Channel. |
| [05-topicos-classes](05-topicos-classes.png) | Tópicos de Eventos (DC02) | Os 4 tópicos (chave, partições, retenção) e os campos de cada mensagem: `EventoIncidente`, `AvisoPoste`, `EventoAuditoria` e erro. |
| [05-topicos-sequencia](05-topicos-sequencia.png) | Tópicos de Eventos (DC02) | Quem publica e quem consome cada tópico, com as chaves de partição e os grupos de consumidores. |
| [06-poste-classes](06-poste-classes.png) | Painel Digital e Heartbeat {O3.2.2.i} | O padrão Observer (Subject `CentralAvisos`, Observer `ObservadorAvisos`, ConcreteObservers `EcraPoste` e `MedidorLatencia`), o `PosteController` e a página do poste. |
| [06-poste-sequencia](06-poste-sequencia.png) | Painel Digital e Heartbeat {O3.2.2.i} | O poste liga-se, recebe o estado e os avisos, perde a ligação (heartbeat) e recupera tudo ao religar. |
| [07-modelo-dados](07-modelo-dados.png) | PostGIS «Base Geoespacial» (PostgreSQL) | As 8 tabelas e as relações entre elas, agrupadas pelos objetos de dados do 4SRS. |

## Gerar os PNG

É preciso Java (já usado no projeto) e o `plantuml.jar` (https://plantuml.com/download). Na pasta do projeto:

```
java -jar plantuml.jar -tpng docs/diagramas/*.puml
```

Os PNG ficam ao lado dos `.puml`. Se os diagramas de classes derem um erro sobre o Graphviz, instalar o Graphviz
(https://graphviz.org/download/) e voltar a correr. Depois de mudar o código, atualizar o `.puml` correspondente e voltar a gerar.
