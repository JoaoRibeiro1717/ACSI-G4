# Contexto do projeto (para o Claude Code)

## O que é
Trabalho de grupo (grupo 4) da UC **Análise e Conceção de Sistemas de Informação (ACSI)**, MEGSI – Universidade do Minho, 2026/27.
Sistema: **PMPU – Plataforma de Mobilidade do Pentágono Urbano** (Viana do Castelo, Braga, Barcelos, Guimarães, V. N. Famalicão).
Metodologia **OpenUP**: M1 = requisitos (Iniciação), M2 = arquitetura com 4SRS, vistas 4+1 e Pipes and Filters (Elaboração),
**M3 = design e implementação (Construção)** ← estamos aqui.

**Apresentação do M3: 17 de dezembro de 2026**, com demonstração ao vivo. O código, os comentários, os textos da interface
e a documentação são em **português de Portugal**.

## O que o professor pediu para o M3
1. Escolher **idealmente 1 cenário** e implementar só esse (não o sistema todo).
2. Para o cenário, escolher os **componentes do diagrama de deployment** do M2 que fazem sentido.
3. Para **cada componente**: **diagrama de classes + diagrama de sequência ou de atividade** (o interior da "caixa negra").
4. Definir o que passa **entre** as caixas: **mensagens JSON**, tópicos e endpoints → está em `docs/contratos.md`.
5. **Pelo menos 1 design pattern GoF** (creational, structural ou behavioral), bem justificado.
6. Implementação com **Apache Camel + Apache Kafka**.

## Cenário escolhido
**Atualização em tempo real dos ecrãs dos postes das paragens quando há um imprevisto** (UC3.2, com UC6.1).
O técnico municipal regista um imprevisto **localizado** (linha → sentido → paragem ou troço) → em **< 10 s (RNF02)**
os ecrãs das paragens afetadas mostram o aviso e as próximas passagens (hora prevista riscada → nova hora, ou "sem serviço").
Paragens antes do local, o outro sentido e as outras linhas não mudam. Âmbito: **viagem** (por defeito no atraso) ou
**período** (por defeito nos outros tipos); só as passagens dessa viagem/período mudam e o imprevisto encerra-se sozinho no fim.
A regra está no `GeradorAvisos` (ver `docs/contratos.md`, secção 1). Também se demonstra: RBAC por município (RNF09), auditoria (RNF10),
falha de um poste isolada e recuperação ao religar (RNF11).

Componentes: Painel do Técnico {O3.2.1.i} · P4 Imprevistos e Postes {O3.2.1.c}/{O3.2.1.d} · P7 RBAC {O6.1.1.c} e Auditoria {O6.2.c}/{O6.2.d}
· Broker Kafka · PostgreSQL · Poste Informativo {O3.2.2.i}. Ficam de fora: P1, P2 (MAP/NAP), P5, P6, app do passageiro.
P3 (simulador) é **extra opcional** – ver "Plano".

## Decisões tomadas (não mudar sem perguntar)
- **Padrão obrigatório: Observer (behavioral)** – `CentralAvisos` (Subject), `ObservadorAvisos` (Observer),
  `EcraPoste` e `MedidorLatencia` (ConcreteObservers). Complementar: **Protection Proxy (structural)** – `RbacProtectionProxy`.
- Pipeline Camel: R1 publica em `pmpu.incidentes` (chave linhaId) → R2 valida, Idempotent Consumer, Splitter → `pmpu.postes.avisos`
  (chave posteId) → R3 notifica a `CentralAvisos`. Dead Letter Channel → `pmpu.erros`. Auditoria → `pmpu.auditoria` → tabela.
- Os postes são **simulados por browsers** (`poste.html?id=...`) ligados por **SSE**; no deployment do M2 seriam MQTT.
- Demo: 1 PC servidor + painel do técnico, 3–4 PCs como ecrãs de paragens diferentes, na mesma rede (hotspot).
- Manter simples e explicável: é um protótipo académico, não um produto.

## Plano (por ordem)
1. **Pôr o projeto a correr** (`docker compose up -d` + aplicação) e corrigir erros de compilação/arranque.
   O projeto foi escrito sem ser compilado – espera-se alguns ajustes.
2. ~~**Passar a rede para a base de dados**~~ (feito): tabelas `linhas`, `postes`, `linha_paragem`, `partidas`, `tecnicos`,
   `autocarros` (além de `incidentes` e `auditoria`); `rede.json` só enche as tabelas vazias. Imprevistos localizados.
3. Testar o guião da demo (`docs/contratos.md`, secção 10) e os testes (`mvn test`).
4. **Extra, só se 1–3 estiverem prontos:** P3 simples – temporizador que move autocarros simulados ao longo das linhas,
   publica posições num tópico Kafka, mapa no painel do técnico (ex.: Leaflet); um imprevisto atrasa os autocarros da linha
   e os postes mostram o ETA recalculado. Cálculo da posição como **Strategy** (simulada agora, GPS real no futuro).
5. Gerar os diagramas por componente em `docs/diagramas/` (PlantUML) a partir do código final.

## Como correr
```
docker compose up -d
mvn spring-boot:run      (ou ./mvnw se existir Maven Wrapper)
```
Painel: http://localhost:8080/painel.html · Poste: http://localhost:8080/poste.html?id=POSTE-BRG-01 · Kafka UI: http://localhost:8090

## Referências no repositório
- `README.md` – instruções e demo em rede
- `docs/contratos.md` – cenário, componentes, JSON, tópicos, endpoints, repetidos/ordem/erros, persistência, padrões, guião da demo
- `docs/diagramas/` – PlantUML (classes do Observer, sequência do cenário)
