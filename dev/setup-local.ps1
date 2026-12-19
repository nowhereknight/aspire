<#
  One-time setup of a LOCAL development copy of ASPIRE.
  Never run this on the production server.

  ASPIRE shares the local Tomcat with the uniform app (as both will share
  IT's Tomcat in production). This script ONLY ADDS ASPIRE's own pieces; it
  never changes server.xml, uniform.xml, or the uniform database.

  What it does:
    1. Builds ASPIRE's local H2 database (~/aspire-dev/aspirelocal, H2 in MySQL mode; before 2026-12-19 aspiredb in Oracle mode) from db/NN_*.sql
       plus dev/dev-seed.sql (FAKE employees 9001-9006), and gives the fake
       sign-in accounts the dev password below:
         9001 ADMIN, 9002 SV day, 9022 SV night, 9003 + 9020 TL day, 9021 TL night, 9004 QUALITY
         (operators 9005, 9010-9019; 9006 terminated)
       and loads the plant structure from aspire-structure-corrected.csv in the
       project folder (or the file given with -StructureCsv), using the same
       structure import as the ADMIN screen.
    2. Checks that Tomcat already has the H2 driver and HTTPS on 8443
       (both set up by the uniform app's dev\setup-local.ps1)
    3. Registers ASPIRE with Tomcat at https://localhost:8443/aspire,
       pointing at target/aspire (run "mvn package" first).
       Tomcat picks it up within seconds; no restart, the uniform app keeps running.

  Usage (from the project folder):
    powershell -ExecutionPolicy Bypass -File dev\setup-local.ps1
    powershell -ExecutionPolicy Bypass -File dev\setup-local.ps1 -ResetDatabase

  -ResetDatabase deletes ASPIRE's local database and rebuilds it from the scripts.
  It unregisters ASPIRE from Tomcat first (the uniform app is not affected).

  Live weather on the side bar time card (owner, 2026-12-10): the plant's location is set below
  (aspire/weatherPoint), so the local server asks the National Weather Service (api.weather.gov, free)
  every 15 minutes. -WeatherContact "someone@example.com" adds who to contact to those calls (the
  service asks apps to say); kept out of this file on purpose.
#>
param([switch]$ResetDatabase, [string]$StructureCsv, [string]$WeatherContact)

$ErrorActionPreference = 'Stop'

# ---------- Locations ----------
$project   = Split-Path -Parent $PSScriptRoot
$tools     = Join-Path $env:USERPROFILE 'tools'
$javaHome  = Join-Path $tools 'jdk-17.0.21+9'
$tomcat    = Join-Path $tools 'apache-tomcat-9.0.98'
$java      = Join-Path $javaHome 'bin\java.exe'
$h2Version = '2.2.224'   # must match pom.xml and the uniform app (shared Tomcat lib)
$h2Jar     = Join-Path $env:USERPROFILE ".m2\repository\com\h2database\h2\$h2Version\h2-$h2Version.jar"
$dbDir     = Join-Path $env:USERPROFILE 'aspire-dev'
$dbFile    = Join-Path $dbDir 'aspirelocal.mv.db'
# "~" = your user folder. AUTO_SERVER lets other tools open the database
# while Tomcat is running.
$dbUrl     = 'jdbc:h2:~/aspire-dev/aspirelocal;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=LOW;AUTO_SERVER=TRUE'
$docBase   = Join-Path $project 'target\aspire'
$contextFile = Join-Path $tomcat 'conf\Catalina\localhost\aspire.xml'
# LOCAL ONLY: password for the fake dev accounts (never used anywhere real).
$devPassword = 'AjinDevPassword1'
# Plant structure loaded every time the database is built (see -StructureCsv).
if (-not $StructureCsv) { $StructureCsv = Join-Path $project 'aspire-structure-corrected.csv' }

foreach ($p in $java, $tomcat, $h2Jar, $docBase) {
    if (-not (Test-Path $p)) { throw "Missing $p. Install tools and run 'mvn package' first." }
}

# Write text files as UTF-8 without a byte-order mark (safest for Tomcat).
function Write-Utf8($path, $text) {
    [IO.File]::WriteAllText($path, $text, (New-Object Text.UTF8Encoding($false)))
}

# ---------- 1. Local database ----------
if ($ResetDatabase) {
    if (Test-Path $contextFile) {
        # Unregister first so Tomcat lets go of the database file.
        Remove-Item $contextFile
        Write-Host 'Unregistered ASPIRE from Tomcat; waiting for it to stop...'
        Start-Sleep -Seconds 15
    }
    if (Test-Path $dbDir) {
        Write-Host 'Deleting ASPIRE local database...'
        Remove-Item -Recurse -Force $dbDir
    }
}
if (Test-Path $dbFile) {
    Write-Host '1. Local database already exists (use -ResetDatabase to rebuild).'
} else {
    Write-Host '1. Building local database from db/ scripts...'
    New-Item -ItemType Directory -Force $dbDir | Out-Null
    $scripts = @(Get-ChildItem (Join-Path $project 'db') -Filter '*.sql' |
                 Where-Object { $_.Name -match '^\d\d_' } | Sort-Object Name | ForEach-Object { $_.FullName })
    $scripts += (Join-Path $project 'dev\dev-seed.sql')
    foreach ($script in $scripts) {
        # (No -password argument: H2's default is blank, and PowerShell 5.1
        #  drops empty '' arguments, which would scramble the rest.
        #  H2 2.x reads scripts as UTF-8, so Korean/Spanish text is kept.)
        & $java -cp $h2Jar org.h2.tools.RunScript -url $dbUrl -user sa -script $script
        if ($LASTEXITCODE -ne 0) { throw "Script $script failed" }
        Write-Host "   ran $(Split-Path -Leaf $script)"
    }
    # Fake sign-in accounts get the dev password (same tool IT uses for the first ADMIN).
    foreach ($id in '9001', '9002', '9003', '9004', '9020', '9021', '9022') {
        & (Join-Path $PSScriptRoot 'set-password.ps1') -AssociateId $id -Password $devPassword | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "Could not set the dev password for $id" }
    }
    Write-Host "   dev accounts 9001 (ADMIN), 9002 (SV day), 9022 (SV night), 9003 + 9020 (TL day), 9021 (TL night), 9004 (QUALITY): password $devPassword"

    # Plant structure from the project's CSV, through the same import ADMIN uses on screen.
    if (Test-Path $structureCsv) {
        $cp = (Join-Path $project 'target\classes') + ';' + $h2Jar
        & $java -cp $cp com.ajinusa.aspire.util.ImportStructureFile $dbUrl sa $structureCsv |
            ForEach-Object { Write-Host "   $_" }
        if ($LASTEXITCODE -ne 0) { throw "Structure import of $structureCsv failed" }
    } else {
        Write-Host "   no structure CSV at $structureCsv; plant structure left empty"
    }
}

# ---------- 2. Check the shared Tomcat (read only) ----------
$tomcatLib = Join-Path $tomcat 'lib'
$h2InTomcat = @(Get-ChildItem $tomcatLib -Filter 'h2-*.jar' | ForEach-Object { $_.Name })
if ($h2InTomcat.Count -eq 0) {
    throw "Tomcat has no H2 driver. Run the uniform app's dev\setup-local.ps1 first."
}
if ($h2InTomcat -notcontains "h2-$h2Version.jar") {
    throw "Tomcat has $($h2InTomcat -join ', ') but ASPIRE expects h2-$h2Version.jar. Align the versions; this script will not replace the uniform app's driver."
}
if ([IO.File]::ReadAllText((Join-Path $tomcat 'conf\server.xml')) -notmatch 'localhost-dev\.p12') {
    throw "Tomcat has no local HTTPS. Run the uniform app's dev\setup-local.ps1 first."
}
Write-Host "2. Shared Tomcat OK (H2 $h2Version, HTTPS 8443)."

# ---------- 3. Register the app ----------
$adpInbox = Join-Path $dbDir 'adp-inbox'
New-Item -ItemType Directory -Force $adpInbox | Out-Null

$weatherContactXml = ''
if ($WeatherContact) {
    $safeContact = [Security.SecurityElement]::Escape($WeatherContact)
    $weatherContactXml = "`n    <Environment name=`"aspire/weatherContact`" type=`"java.lang.String`" value=`"$safeContact`" override=`"false`" />"
}

$contextXml = @"
<?xml version="1.0" encoding="UTF-8"?>
<!-- LOCAL DEVELOPMENT ONLY. Written by ASPIRE's dev/setup-local.ps1.
     Production uses IT's MySQL DataSource. -->
<Context docBase="$docBase" reloadable="true">
    <Resource name="jdbc/AspireDB" auth="Container" type="javax.sql.DataSource"
              driverClassName="org.h2.Driver"
              url="$dbUrl"
              username="sa" password=""
              maxTotal="10" maxIdle="2" maxWaitMillis="10000" />
    <Environment name="aspire/adpImportDir" type="java.lang.String" value="$adpInbox" override="false" />
    <!-- Development only: testers may move the time with the slider in the time bar. -->
    <Environment name="aspire/devClock" type="java.lang.String" value="true" override="false" />
    <!-- Live weather for the time card: the plant (National Weather Service, free). -->
    <Environment name="aspire/weatherPoint" type="java.lang.String" value="32.7426,-85.2875" override="false" />$weatherContactXml
</Context>
"@
Write-Utf8 $contextFile $contextXml
Write-Host '3. App registered at https://localhost:8443/aspire'
Write-Host "   ADP drop folder (local test): $adpInbox"
Write-Host ''
Write-Host 'Done. If Tomcat is running, ASPIRE starts within a few seconds:'
Write-Host '   https://localhost:8443/aspire/health'
Write-Host "If Tomcat is stopped, start it with the uniform app's dev\tomcat.ps1 start (it serves both apps)."
