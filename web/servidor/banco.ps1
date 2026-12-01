<#
.SYNOPSIS
  Banco de teste por branch ("database branching"): cada branch do Git tem o SEU banco, para um teste não sobrepor o outro.

.DESCRIPTION
  Cada programador tem o próprio PostgreSQL no Docker da própria máquina (contêiner helplixo-banco, só 127.0.0.1).
  Dentro dele, cada branch ganha um banco: master -> "helplixo"; outra branch -> "helplixo_<nome_da_branch>".
  O Flyway cria as tabelas e a carga inicial põe os exemplos. Ao terminar a branch (merge), apague o banco dela.
  Nenhuma senha fica no Git: a do banco é aleatória e fica em %USERPROFILE%\.helplixo-teste\senha-banco.txt.

.EXAMPLE
  .\banco.ps1 preparar            # 1ª vez na máquina: cria o contêiner e a senha aleatória
  .\banco.ps1 subir               # sobe o servidor no banco da branch atual (cria o banco se faltar)
  .\banco.ps1 subir -Copiar       # o banco novo nasce como CÓPIA do banco da master (com os dados dela)
  .\banco.ps1 listar              # mostra os bancos de cada branch
  .\banco.ps1 apagar              # apaga o banco da branch atual (pede confirmação)
  .\banco.ps1 apagar -Branch x    # apaga o banco de outra branch
  Se o Windows bloquear scripts: powershell -ExecutionPolicy Bypass -File .\banco.ps1 subir
#>
param(
    [Parameter(Position = 0)] [ValidateSet('preparar', 'subir', 'criar', 'listar', 'apagar')] [string] $Acao = 'subir',
    [string] $Branch,
    [switch] $Copiar
)
$ErrorActionPreference = 'Stop'
$Conteiner = 'helplixo-banco'
$Porta = 54322
$PastaSegredos = Join-Path $env:USERPROFILE '.helplixo-teste'
$ArquivoSenha = Join-Path $PastaSegredos 'senha-banco.txt'
$BancoPrincipal = 'helplixo'

function Invoke-Psql([string] $sql, [string] $banco = $BancoPrincipal) {
    $saida = docker exec $Conteiner psql -U helplixo -d $banco -v ON_ERROR_STOP=1 -tAc $sql
    if ($LASTEXITCODE -ne 0) { throw "O PostgreSQL recusou: $sql" }
    return $saida
}

function Get-NomeDoBanco([string] $b) {
    if (-not $b) { $b = (git -C $PSScriptRoot branch --show-current).Trim() }
    if (-not $b) { throw 'Não consegui descobrir a branch atual do Git.' }
    if ($b -in @('master', 'main')) { return $BancoPrincipal }
    # só letras minúsculas, números e "_": o nome vai dentro do SQL, então nada de aspas ou espaços
    $limpo = ($b.ToLower() -replace '[^a-z0-9]+', '_').Trim('_')
    $nome = "helplixo_$limpo"
    if ($nome.Length -gt 63) { $nome = $nome.Substring(0, 63) }
    return $nome
}

function Assert-Banco {
    docker info *> $null
    if ($LASTEXITCODE -ne 0) { throw 'O Docker não está ligado. Abra o Docker Desktop e tente de novo.' }
    if (-not (docker ps -a --format '{{.Names}}' | Select-String -SimpleMatch -Quiet $Conteiner)) {
        throw "O contêiner $Conteiner não existe nesta máquina. Rode primeiro: .\banco.ps1 preparar"
    }
    docker start $Conteiner *> $null
    for ($i = 0; $i -lt 30; $i++) {
        docker exec $Conteiner pg_isready -U helplixo -d $BancoPrincipal *> $null
        if ($LASTEXITCODE -eq 0) { return }
        Start-Sleep 1
    }
    throw 'O banco não respondeu em 30 segundos.'
}

function New-BancoDaBranch([string] $nome) {
    if (Invoke-Psql "select 1 from pg_database where datname = '$nome'") { Write-Host "Banco $nome já existe."; return }
    if ($Copiar -and $nome -ne $BancoPrincipal) {
        # "template" copia tudo (tabelas e dados). Exige que ninguém esteja conectado ao banco da master nesse instante.
        Invoke-Psql "select pg_terminate_backend(pid) from pg_stat_activity where datname = '$BancoPrincipal' and pid <> pg_backend_pid()" 'postgres' | Out-Null
        Invoke-Psql "create database $nome template $BancoPrincipal" 'postgres' | Out-Null
        Write-Host "Banco $nome criado como cópia de $BancoPrincipal."
    } else {
        Invoke-Psql "create database $nome" 'postgres' | Out-Null
        Write-Host "Banco $nome criado vazio: o Flyway cria as tabelas e a carga inicial põe os exemplos ao subir."
    }
}

switch ($Acao) {
    'preparar' {
        if (docker ps -a --format '{{.Names}}' | Select-String -SimpleMatch -Quiet $Conteiner) { Write-Host "O contêiner $Conteiner já existe."; break }
        New-Item -ItemType Directory -Force $PastaSegredos | Out-Null
        if (-not (Test-Path $ArquivoSenha)) {
            $bytes = New-Object byte[] 24
            [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
            [Convert]::ToBase64String($bytes).Replace('+', 'x').Replace('/', 'y').Replace('=', '') | Out-File -Encoding ascii -NoNewline $ArquivoSenha
        }
        $senha = (Get-Content $ArquivoSenha -Raw).Trim()
        # 127.0.0.1: só esta máquina acessa; ninguém da rede chega ao banco de teste
        docker run -d --name $Conteiner --restart unless-stopped -p "127.0.0.1:${Porta}:5432" -e POSTGRES_USER=helplixo `
            -e POSTGRES_DB=$BancoPrincipal -e "POSTGRES_PASSWORD=$senha" -v helplixo-dados:/var/lib/postgresql/data postgres:17-alpine | Out-Null
        Write-Host "Contêiner $Conteiner criado. Senha guardada em $ArquivoSenha (fora do Git)."
    }
    'listar' {
        Assert-Banco
        $atual = Get-NomeDoBanco $Branch
        Invoke-Psql "select datname from pg_database where datname like 'helplixo%' order by 1" 'postgres' |
            ForEach-Object { if ($_ -eq $atual) { "* $_  (branch atual)" } else { "  $_" } }
    }
    'criar' {
        Assert-Banco
        New-BancoDaBranch (Get-NomeDoBanco $Branch)
    }
    'apagar' {
        Assert-Banco
        $nome = Get-NomeDoBanco $Branch
        if ($nome -eq $BancoPrincipal) { throw "O banco da master ($BancoPrincipal) não é apagado por aqui." }
        if (-not (Invoke-Psql "select 1 from pg_database where datname = '$nome'" 'postgres')) { Write-Host "Banco $nome não existe."; break }
        $ok = Read-Host "Apagar o banco $nome e tudo o que está nele? (digite sim)"
        if ($ok -ne 'sim') { Write-Host 'Nada foi apagado.'; break }
        Invoke-Psql "drop database $nome with (force)" 'postgres' | Out-Null
        Write-Host "Banco $nome apagado."
    }
    'subir' {
        Assert-Banco
        $nome = Get-NomeDoBanco $Branch
        New-BancoDaBranch $nome
        $env:HELPLIXO_BANCO_URL = "jdbc:postgresql://127.0.0.1:${Porta}/$nome"
        $env:HELPLIXO_BANCO_SENHA = (Get-Content $ArquivoSenha -Raw).Trim()
        if (-not $env:HELPLIXO_SENHA_INICIAL) { Write-Warning 'HELPLIXO_SENHA_INICIAL não definida: quem não trocou a senha não consegue entrar.' }
        Write-Host "Subindo o servidor no banco $nome ..."
        Push-Location $PSScriptRoot
        try { mvn spring-boot:run '-Dspring-boot.run.profiles=banco' } finally { Pop-Location }
    }
}
