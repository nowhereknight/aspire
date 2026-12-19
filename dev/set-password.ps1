<#
  LOCAL DEVELOPMENT ONLY: set a password (and optionally a role) for an
  employee in ASPIRE's local H2 database, so you can sign in at
  https://localhost:8443/aspire/signin

    powershell -ExecutionPolicy Bypass -File dev\set-password.ps1 -AssociateId 9001
    powershell -ExecutionPolicy Bypass -File dev\set-password.ps1 -AssociateId 9005 -Role TL

  Without -Password you are asked to type it twice (hidden). Minimum 12 characters.
  Works while Tomcat is running. Run "mvn package" first.

  In production IT runs the same tool (com.ajinusa.aspire.util.SetUserPassword)
  against MySQL; see README.md "First administrator".
#>
param(
    [Parameter(Mandatory = $true)][string]$AssociateId,
    [ValidateSet('ADMIN', 'SV', 'TL', 'QUALITY')][string]$Role,
    [string]$Password
)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$java    = Join-Path $env:USERPROFILE 'tools\jdk-17.0.21+9\bin\java.exe'
$m2      = Join-Path $env:USERPROFILE '.m2\repository'
$classes = Join-Path $project 'target\classes'
$cp = @(
    $classes,
    (Join-Path $m2 'org\mindrot\jbcrypt\0.4\jbcrypt-0.4.jar'),
    (Join-Path $m2 'com\h2database\h2\2.2.224\h2-2.2.224.jar')
) -join ';'

if (-not (Test-Path $classes)) { throw "Run 'mvn package' first." }

# Must match the URL in dev/setup-local.ps1.
$dbUrl = 'jdbc:h2:~/aspire-dev/aspirelocal;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=LOW;AUTO_SERVER=TRUE'

$toolArgs = @($dbUrl, 'sa', $AssociateId)
if ($Role) { $toolArgs += $Role }
if ($Password) {
    # Scripted use (setup-local.ps1): the tool reads the password twice from input.
    # Send plain UTF-8 without the invisible byte-order mark PowerShell may add.
    $OutputEncoding = New-Object Text.UTF8Encoding($false)
    "$Password`n$Password`n" | & $java -cp $cp com.ajinusa.aspire.util.SetUserPassword @toolArgs
} else {
    & $java -cp $cp com.ajinusa.aspire.util.SetUserPassword @toolArgs
}
exit $LASTEXITCODE
