# ACSI-G4 · PMPU – Protótipo M3

Plataforma de Mobilidade do Pentágono Urbano (ACSI, MEGSI – UMinho, 2026/27), grupo 4.

**Cenário do M3:** atualização em tempo real dos ecrãs dos postes das paragens quando há um imprevisto.
O técnico regista um imprevisto numa linha e, em menos de 10 s, os ecrãs das paragens afetadas mostram o aviso.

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
| Ecrã de um poste | http://localhost:8080/poste.html?id=POSTE-BRG-01 |
| Kafka UI | http://localhost:8090 |

Testes unitários: `mvn test`.

## Demo com vários PCs

1. Todos os PCs na **mesma rede** (de preferência um **hotspot de telemóvel**; o eduroam pode bloquear ligações entre PCs).
2. No PC servidor, descobrir o IP (`ipconfig` no Windows, `ip a` no Linux/Mac) e permitir a porta **8080** na firewall.
3. Em cada PC de paragem, abrir `http://<IP-do-servidor>:8080/poste.html?id=POSTE-BRG-01`
   (trocar o id: `POSTE-GMR-01`, `POSTE-BCL-01`, `POSTE-VNF-01`) e pôr o browser em ecrã inteiro (F11).
4. No PC servidor, abrir o painel do técnico e seguir o guião em `docs/contratos.md` (secção 10).

## Estrutura

```
src/main/java/pt/uminho/pmpu/
  rede/         linhas, paragens e técnicos (rede.json)
  incidentes/   registo de imprevistos + Protection Proxy (RBAC)
  avisos/       Observer: CentralAvisos (Subject), EcraPoste e MedidorLatencia (Observers)
  camel/        rotas Camel (Pipes and Filters, EIP) e ligação ao Kafka
  auditoria/    auditoria e registo de erros
src/main/resources/
  application.yml, rede.json
  static/       painel.html, poste.html, index.html
docs/
  contratos.md  cenário, componentes, JSON, tópicos, regras e demo
  diagramas/    PlantUML dos diagramas de design
```

## Trabalhar em grupo

- Cada um trabalha numa branch (`git checkout -b nome-da-tarefa`) e abre um Pull Request para a `main`.
- Não fazer push de passwords nem de ficheiros `.env`.
