#!/bin/sh
# Põe a demo "a zeros": apaga os imprevistos e os registos de auditoria dos ensaios.
# FERRAMENTA DE BASTIDORES, só para ensaios: não faz parte do sistema. Na PMPU a auditoria
# só se acrescenta (RNF10); aqui limpa-se apenas a base de dados do protótipo antes da apresentação.
# A rede (linhas, paragens, horários, técnicos, autocarros) fica como está.
#
# Uso (na pasta do projeto, com o Docker a correr):
#   1. parar a aplicação (Ctrl+C no terminal do mvn spring-boot:run)
#   2. sh scripts/limpar-demo.sh
#   3. voltar a arrancar a aplicação e fazer refresh ao painel e aos postes
set -e
docker exec pmpu-postgres psql -U pmpu -d pmpu -c "TRUNCATE TABLE incidentes, auditoria RESTART IDENTITY;"
echo "Demo a zeros: sem imprevistos nem registos de auditoria."
echo "Arranque a aplicação (mvn spring-boot:run) e faça refresh ao painel e aos postes."
