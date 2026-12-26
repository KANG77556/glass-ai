param(
  [Parameter(Mandatory=$true)][string]$UnsignedApk,
  [Parameter(Mandatory=$true)][string]$OutputApk,
  [switch]$InitializeKey
)
$ErrorActionPreference='Stop'
$unsigned=(Resolve-Path -LiteralPath $UnsignedApk).Path
$output=[IO.Path]::GetFullPath($OutputApk)
if(Test-Path -LiteralPath $output){throw 'Refusing to overwrite output.'}
if($output -match '[\\/]release[\\/]'){throw 'Refusing repository release directory.'}
$root=Join-Path $env:LOCALAPPDATA 'GlassAI-Next\Signing'
$key=Join-Path $root 'next-release.p12'
$protected=Join-Path $root 'password.dpapi'
$bt=Join-Path $env:LOCALAPPDATA 'Android\Sdk\build-tools\36.0.0'
$sign=Join-Path $bt 'apksigner.bat'
$align=Join-Path $bt 'zipalign.exe'
$aapt=Join-Path $bt 'aapt2.exe'
$identity=(& $aapt dump badging $unsigned | Select-String '^package:').Line
if($LASTEXITCODE -ne 0 -or $identity -notmatch "name='kr.glassai.next'"){throw 'Not a Next APK.'}
$secure=$null
$plain=$null
$aligned=$output+'.aligned.tmp'
try {
  if($InitializeKey){
    if(Test-Path -LiteralPath $root){throw 'Signing location already exists. Refusing to overwrite existing key.'}
    New-Item -ItemType Directory -Path $root | Out-Null
    $sid=[Security.Principal.WindowsIdentity]::GetCurrent().User
    $acl=Get-Acl -LiteralPath $root
    $acl.SetAccessRuleProtection($true,$false)
    $rule=New-Object System.Security.AccessControl.FileSystemAccessRule($sid,'FullControl','ContainerInherit,ObjectInherit','None','Allow')
    $acl.SetAccessRule($rule)
    Set-Acl -LiteralPath $root -AclObject $acl
    $random=[byte[]]::new(32)
    $rng=[Security.Cryptography.RandomNumberGenerator]::Create()
    try{$rng.GetBytes($random)}finally{$rng.Dispose()}
    $plain=[Convert]::ToBase64String($random)
    [Array]::Clear($random,0,$random.Length)
    $secure=ConvertTo-SecureString $plain -AsPlainText -Force
    $secure | ConvertFrom-SecureString | Set-Content -LiteralPath $protected -Encoding ASCII
    $env:NEXT_SIGN_PASS=$plain
    & keytool -genkeypair -keystore $key -storetype PKCS12 -storepass:env NEXT_SIGN_PASS -keypass:env NEXT_SIGN_PASS -alias glass-ai-next -keyalg RSA -keysize 3072 -validity 36500 -dname 'CN=Glass AI Next'
    if($LASTEXITCODE -ne 0){throw 'Key creation failed; do not overwrite partial state.'}
  } else {
    if(!(Test-Path -LiteralPath $key) -or !(Test-Path -LiteralPath $protected)){throw 'Existing Next signing material unavailable.'}
    $secure=(Get-Content -LiteralPath $protected -Raw).Trim() | ConvertTo-SecureString
    $ptr=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try{$plain=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)}
    $env:NEXT_SIGN_PASS=$plain
  }
  & $align -f -p 4 $unsigned $aligned
  if($LASTEXITCODE -ne 0){throw 'Alignment failed.'}
  & $sign sign --ks $key --ks-type PKCS12 --ks-key-alias glass-ai-next --ks-pass env:NEXT_SIGN_PASS --key-pass env:NEXT_SIGN_PASS --min-sdk-version 31 --out $output $aligned
  if($LASTEXITCODE -ne 0){throw 'Signing failed.'}
  & $align -c -p 4 $output
  if($LASTEXITCODE -ne 0){throw 'Signed alignment verification failed.'}
  $cert=& $sign verify --verbose --print-certs --min-sdk-version 31 $output
  if($LASTEXITCODE -ne 0){throw 'Signature verification failed.'}
  $cert | Select-String 'Verifies|Signer #1 certificate DN|Signer #1 certificate SHA-256 digest'
  $digest=($cert | Select-String 'Signer #1 certificate SHA-256 digest').Line.Split(':')[-1].Trim()
  if(!$digest -or $digest -eq '750638776b5b2bade5e212121dc62db6853a515f499ca6327b875cc29354f148'){throw 'Unexpected original certificate collision.'}
  & $aapt dump badging $output | Select-String '^package:|^application-label:'
  Get-FileHash -LiteralPath $output -Algorithm SHA256 | Select-Object Hash
  Write-Output ('APK_BYTES '+(Get-Item -LiteralPath $output).Length)
} finally {
  Remove-Item Env:NEXT_SIGN_PASS -ErrorAction SilentlyContinue
  $plain=$null
  if($secure){$secure.Dispose()}
  if(Test-Path -LiteralPath $aligned){Remove-Item -LiteralPath $aligned -ErrorAction SilentlyContinue}
}

