# Prints docs\handoff\ASPIRE_Installation_Manual.html to a PDF next to it, with Microsoft Edge (no extra tools).
# Run from anywhere:  powershell -File docs\handoff\make-pdf.ps1
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$html = Join-Path $here 'ASPIRE_Installation_Manual.html'
$pdf  = Join-Path $here 'ASPIRE_Installation_Manual.pdf'
$edge = "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe"
if (-not (Test-Path $edge)) { $edge = "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe" }
# A throw-away browser profile, so the print never touches the user's own Edge.
$profileDir = Join-Path $env:TEMP ('aspire-pdf-' + [guid]::NewGuid().ToString('N'))
$url = 'file:///' + $html.Replace('\', '/')
& $edge "--user-data-dir=$profileDir" --headless=new --disable-gpu --no-pdf-header-footer "--print-to-pdf=$pdf" $url 2>$null | Out-Null
Start-Sleep -Seconds 2
Remove-Item $profileDir -Recurse -Force -ErrorAction SilentlyContinue
if (Test-Path $pdf) { "Written: $pdf" } else { "PDF not written" }
