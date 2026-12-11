# ACSI-G4 · PMPU – Protótipo M3

Plataforma de Mobilidade do Pentágono Urbano (ACSI, MEGSI – UMinho, 2026/27), grupo 4.

**Cenário do M3:** atualização em tempo real dos ecrãs dos postes das paragens quando há um imprevisto.
O técnico regista um imprevisto localizado (linha → sentido → paragem ou troço) para **uma viagem** (atraso de um
autocarro) ou para **um período** (corte de via, desvio, paragem suprimida) e, em menos de 10 s, os ecrãs das paragens
afetadas mostram o aviso e, só nas passagens afetadas, a hora prevista riscada e a nova hora. As paragens antes do
local, o outro sentido e as outras linhas não mudam. No fim da viagem ou do período, o imprevisto encerra-se sozinho.

Tecnologias: Java 21 · Spring Boot 3.3 · Apache Camel 4.8 · Apache Kafka 3.9 (KRaft) · PostgreSQL 16 · Docker.

Contratos (mensagens JSON, tópicos, endpoints, padrões e guião da demo): [`docs/contratos.md`](docs/contratos.md).

## Pré-requisitos

- Java 21 (JDK) e Maven 3.9+ (ou usar o IntelliJ, que traz o Maven)
- Docker Desktop

## Como correr

```bash
# 1. Infraestrutura (Kafka, PostgreSQL e Kafka UI)
docker compose up -d

# 2. Aplicação
mvn spring-boot:run
```

Depois abrir:

| O quê | Endereço |
|---|---|
| Página inicial | http://localhost:8080 |
| Painel do técnico | http://localhost:8080/painel.html |
| Ecrã de um poste | http://localhost:8080/poste.html?id=POSTE-GMR-03 |
| Kafka UI | http://localhost:8090 |

Testes: `mvn test` (usam uma base de dados H2 em memória com o `rede.json`; não precisam de Docker).

### A rede (base de dados)

No primeiro arranque, o `CarregadorRede` enche as tabelas `linhas`, `postes`, `linha_paragem`, `partidas`,
`tecnicos` e `autocarros` a partir de `src/main/resources/rede.json` (só as que estiverem vazias).
Rede de demonstração: 5 concelhos, 6 linhas, 13 paragens, dois sentidos, partidas de 30 em 30 min
e um técnico por concelho (`tecnico.viana`, `tecnico.braga`, `tecnico.barcelos`, `tecnico.guimaraes`, `tecnico.famalicao`).
Detalhes em [`docs/contratos.md`](docs/contratos.md), secção 7.

Para recomeçar do zero (por exemplo, depois de mudar o `rede.json` ou se houver imprevistos antigos de uma versão anterior):

```bash
docker compose down -v
docker compose up -d
```

## Demo com vários PCs

1. Todos os PCs na **mesma rede** (de preferência um **hotspot de telemóvel**; o eduroam pode bloquear ligações entre PCs).
2. No PC servidor, descobrir o IP (`ipconfig` no Windows, `ip a` no Linux/Mac) e permitir a porta **8080** na firewall.
3. Em cada PC de paragem, abrir `http://<IP-do-servidor>:8080/poste.html?id=POSTE-BRG-02`
   (trocar o id: `POSTE-GMR-03`, `POSTE-GMR-02`, `POSTE-BCL-01`) e pôr o browser em ecrã inteiro (F11).
4. No PC servidor, abrir o painel do técnico e seguir o guião em `docs/contratos.md` (secção 10).
5. Em cada poste, carregar uma vez em **🔇 Ativar som** (rodapé): o browser só deixa tocar som depois de um clique.
   A partir daí, cada aviso novo toca um sinal e é lido em voz alta. A voz é a do browser; no Windows,
   para ter voz de Portugal, instalar a voz "Português (Portugal)" em Definições → Hora e idioma → Voz.
6. **QR code dos postes:** com o PC servidor já ligado ao hotspot, abrir `http://localhost:8080/qr.html` e imprimir
   os autocolantes (um por paragem). O QR guarda o IP do servidor nessa rede: se no dia o IP mudar, os autocolantes
   deixam de funcionar. Nesse caso, mostrar o QR no ecrã (painel → Paragens → "QR") ou fixar o IP em
   `pmpu.demo.endereco` (`application.yml`).
7. **Pôr a demo a zeros** antes de apresentar (apaga os imprevistos e a auditoria dos ensaios; a rede fica):
   parar a aplicação, correr `powershell -ExecutionPolicy Bypass -File scripts\limpar-demo.ps1`
   (Mac/Linux: `sh scripts/limpar-demo.sh`) e voltar a arrancar a aplicação.

O mapa do painel funciona sem internet: o Leaflet está no projeto (`static/vendor/`) e, se o mapa de fundo
do OpenStreetMap não carregar, ficam as linhas, as paragens e os autocarros sobre um fundo neutro.

## Estrutura

```
src/main/java/pt/uminho/pmpu/
  rede/         entidades e repositórios da rede (linhas, postes, linha_paragem, partidas, técnicos, autocarros),
                RedeService (percursos e horários) e CarregadorRede (rede.json → tabelas vazias)
  incidentes/   registo de imprevistos + Protection Proxy (RBAC)
  avisos/       GeradorAvisos (efeito do imprevisto em cada paragem) e
                Observer: CentralAvisos (Subject), EcraPoste e MedidorLatencia (Observers)
  camel/        rotas Camel (Pipes and Filters, EIP) e ligação ao Kafka
  auditoria/    auditoria e registo de erros
src/main/resources/
  application.yml, rede.json (dados iniciais da rede)
  static/       painel.html, poste.html, index.html
docs/
  contratos.md  cenário, componentes, JSON, tópicos, regras e demo
  diagramas/    PlantUML (+ PNG) dos diagramas de design por componente – ver docs/diagramas/README.md
```

## Trabalhar em grupo

- Cada um trabalha numa branch (`git checkout -b nome-da-tarefa`) e abre um Pull Request para a `main`.
- Não fazer push de passwords nem de ficheiros `.env`.
