$ErrorActionPreference = 'Stop'
$path = Join-Path $PSScriptRoot '../.env'
if (!(Test-Path $path)) { Copy-Item "$path.example" $path }
$lines = @(Get-Content $path)
$random = [Security.Cryptography.RandomNumberGenerator]::Create()
foreach ($key in 'POSTGRES_PASSWORD','JWT_SECRET','DEMO_ADMIN_PASSWORD','DEMO_CUSTOMER_PASSWORD','DEMO_EMPLOYEE_PASSWORD') {
    if ($lines -match "^$key=.+") { continue }
    $bytes = New-Object byte[] 32
    $random.GetBytes($bytes)
    $value = [Convert]::ToBase64String($bytes)
    if ($key.StartsWith('DEMO_')) { $value = 'aZ7!' + $value }
    $lines = @($lines | Where-Object { $_ -ne "$key=" }) + "$key=$value"
}
$random.Dispose()
if (!($lines -match '^SPRING_PROFILES_ACTIVE=')) { $lines += 'SPRING_PROFILES_ACTIVE=dev' }
Set-Content -Path $path -Encoding ascii -Value $lines
