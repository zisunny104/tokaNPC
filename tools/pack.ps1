# 將 packs/ 內每個角色包壓成 output/<id>-<版本>.zip，可直接放進 plugins/tokaNPC/npcs/。
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
Add-Type -AssemblyName System.IO.Compression,System.IO.Compression.FileSystem
New-Item -ItemType Directory -Force "$root/output" | Out-Null
foreach($pack in Get-ChildItem "$root/packs" -Directory){
  $version=[regex]::Match((Get-Content -Raw -Encoding UTF8 "$($pack.FullName)/npc.yml"),'(?m)^version:\s*([0-9.]+)').Groups[1].Value
  if(-not $version){throw "$($pack.Name) 缺少 version"}
  $file="$root/output/$($pack.Name)-$version.zip"
  if(Test-Path $file){Remove-Item $file}
  $zip=[IO.Compression.ZipFile]::Open($file,'Create')
  try{
    foreach($item in Get-ChildItem $pack.FullName -File -Recurse){
      $entry=$pack.Name+$item.FullName.Substring($pack.FullName.Length).Replace('\','/')
      [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$item.FullName,$entry)
    }
  }finally{$zip.Dispose()}
  Write-Output $file
}
