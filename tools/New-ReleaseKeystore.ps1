# Run in an interactive local PowerShell console. The password is entered in keytool.
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$keytool = (Get-Command keytool.exe -CommandType Application -ErrorAction Stop).Source
$signingDirectory = [IO.Path]::Combine($env:LOCALAPPDATA, 'NanoMoney', 'Signing')
$keystore = Join-Path $signingDirectory 'nano-money-release.p12'
$alias = 'nano-money-release'

if (Test-Path -LiteralPath $keystore) {
    throw "Keystore sudah ada di $keystore. Pertahankan file tersebut."
}

New-Item -ItemType Directory -Path $signingDirectory -Force | Out-Null
foreach ($directory in @($signingDirectory, (Split-Path -Parent $signingDirectory))) {
    if ((Get-Item -LiteralPath $directory).Attributes -band [IO.FileAttributes]::ReparsePoint) {
        throw "Folder signing harus berupa folder lokal biasa: $directory"
    }
}

# Generate beside the destination and move without overwriting any existing key.
$pendingFile = Join-Path $signingDirectory ("pending-{0}.p12" -f [guid]::NewGuid())
Write-Host "Tujuan: $keystore"
Write-Host 'Masukkan dan konfirmasi password baru di prompt keytool. Ketikan tidak terlihat.'
try {
    & $keytool -genkeypair -keystore $pendingFile -storetype PKCS12 -alias $alias -keyalg RSA -keysize 3072 -validity 36525 -dname 'CN=Nano Money, O=Nano Money, C=ID'
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $pendingFile -PathType Leaf)) {
        throw 'keytool belum berhasil membuat keystore.'
    }
    [IO.File]::Move($pendingFile, $keystore)
}
finally {
    if (Test-Path -LiteralPath $pendingFile -PathType Leaf) {
        Remove-Item -LiteralPath $pendingFile
    }
}

Write-Host "Keystore dibuat: $keystore"
Write-Host "Alias: $alias"
Write-Host 'Buat dua salinan terenkripsi pada media terpisah dan simpan password secara terpisah.'
