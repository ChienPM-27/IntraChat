[CmdletBinding()]
param([int]$Port=9090,[string]$Database="data/intrachat-server.db",[string]$JavaHome)
$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
    $jar=Join-Path $PSScriptRoot 'target/intrachat-0.1.0-SNAPSHOT.jar'
    if(!(Test-Path $jar)){throw 'Build first: .\mvnw.cmd package'}
    if($JavaHome){$java=Join-Path $JavaHome 'bin/java.exe'}else{$java='java'}
    & $java -jar $jar --server $Port $Database
    if($LASTEXITCODE -ne 0){throw "Auth server exited with code $LASTEXITCODE"}
} finally {Pop-Location}
