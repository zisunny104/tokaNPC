param([string]$Maven='mvn',[string]$Repository=(Join-Path (Split-Path $PSScriptRoot -Parent) 'plugin-modernization/build/m2'))
$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
  & $Maven "-Dmaven.repo.local=$Repository" clean package
  if($LASTEXITCODE -ne 0){throw '編譯或測試失敗'}
  $pom=[xml](Get-Content -Raw pom.xml);$name=$pom.project.artifactId;$version=$pom.project.version
  New-Item -ItemType Directory -Force output | Out-Null
  Copy-Item "target/$name-$version.jar" output -Force
  $shared=Join-Path (Split-Path $PSScriptRoot -Parent) 'plugin-modernization/output'
  New-Item -ItemType Directory -Force $shared | Out-Null
  Copy-Item "target/$name-$version.jar" $shared -Force
  & "$PSScriptRoot/tools/pack.ps1"
  Get-FileHash "output/$name-$version.jar"
}finally{Pop-Location}
