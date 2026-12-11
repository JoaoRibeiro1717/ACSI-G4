# Põe a demo "a zeros": apaga os imprevistos e os registos de auditoria dos ensaios.
# FERRAMENTA DE BASTIDORES, só para ensaios: não faz parte do sistema. Na PMPU a auditoria
# só se acrescenta (RNF10); aqui limpa-se apenas a base de dados do protótipo antes da apresentação.
# A rede (linhas, paragens, horários, técnicos, autocarros) fica como está.
#
# Uso (na pasta do projeto, com o Docker a correr):
#   1. parar a aplicação (Ctrl+C no terminal do mvn spring-boot:run)
#   2. powershell -ExecutionPolicy Bypass -File scripts\limpar-demo.ps1
#   3. voltar a arrancar a aplicação e fazer refresh ao painel e aos postes

$ErrorActionPreference = "Stop"

$aCorrer = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if ($aCorrer) {
    Write-Host "Atenção: a aplicação parece estar a correr (porta 8080)." -ForegroundColor Yellow
    Write-Host "Pare-a primeiro (Ctrl+C no mvn spring-boot:run), senão os ecrãs continuam a mostrar os avisos antigos."
    $resposta = Read-Host "Continuar mesmo assim? (s/N)"
    if ($resposta -notmatch '^[sS]') { exit 1 }
}

docker exec pmpu-postgres psql -U pmpu -d pmpu -c "TRUNCATE TABLE incidentes, auditoria RESTART IDENTITY;"
if ($LASTEXITCODE -ne 0) {
    Write-Host "Não foi possível limpar a base de dados. O Docker está a correr (docker compose up -d)?" -ForegroundColor Red
    exit 1
}
Write-Host "Demo a zeros: sem imprevistos nem registos de auditoria." -ForegroundColor Green
Write-Host "Arranque a aplicação (mvn spring-boot:run) e faça refresh ao painel e aos postes."
