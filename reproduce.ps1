param(
    [string]$OutputDirectory = 'reproduced-results',
    [string]$ClassPath = (Join-Path $PSScriptRoot 'arq_repo/build')
)

$ErrorActionPreference = 'Stop'
if (Test-Path -LiteralPath $OutputDirectory) {
    throw "Choose a new output directory. This path already exists: $OutputDirectory"
}
$output = New-Item -ItemType Directory -Path $OutputDirectory

function Invoke-Experiment {
    param([string]$Protocol, [int]$Window, [string]$Loss, [int]$Burst, [int]$Runs = 10)

    $rows = @(& java -cp $ClassPath ARQBurst $Protocol $Window 30 125000 10000 125 $Loss $Burst 0 $Runs 1)
    if ($LASTEXITCODE -ne 0 -or $rows.Count -ne $Runs) {
        throw "Simulation failed for $Protocol N=$Window p=$Loss L=$Burst (Java exit $LASTEXITCODE, $($rows.Count) rows)."
    }
    $rows
}

function Save-Results {
    param([string]$Name, [string[]]$Rows)

    $path = Join-Path $output.FullName $Name
    # Match the reference CSVs: UTF-16 LE with BOM, CRLF, and no header.
    $encoding = [Text.Encoding]::Unicode
    $stream = [IO.File]::Open($path, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write)
    try {
        $writer = [IO.StreamWriter]::new($stream, $encoding)
        try {
            $writer.NewLine = "`r`n"
            foreach ($row in $Rows) { $writer.WriteLine($row) }
        } finally {
            $writer.Dispose()
        }
    } finally {
        $stream.Dispose()
    }
    Write-Host "Wrote $($Rows.Count) rows to $path"
}

$rows = foreach ($length in 2, 5, 20, 50) {
    Invoke-Experiment SAW 1 '0.05' $length
    Invoke-Experiment GBN 32 '0.05' $length
    Invoke-Experiment SR 32 '0.05' $length
}
Save-Results 'resultatsA.csv' $rows

$rows = foreach ($loss in '0.01', '0.02', '0.10') {
    foreach ($length in 0, 10) {
        Invoke-Experiment SAW 1 $loss $length
        Invoke-Experiment GBN 32 $loss $length
        Invoke-Experiment SR 32 $loss $length
    }
}
Save-Results 'resultatsB.csv' $rows

$rows = foreach ($window in 2, 4, 8, 16) {
    Invoke-Experiment GBN $window '0.05' 10
    Invoke-Experiment SR $window '0.05' 10
}
Save-Results 'resultatsC.csv' $rows

$rows = @(
    foreach ($condition in @(@('0', 1), @('0.05', 10))) {
        $loss, $runs = $condition
        Invoke-Experiment SAW 1 $loss 0 $runs
        Invoke-Experiment GBN 8 $loss 0 $runs
        Invoke-Experiment GBN 32 $loss 0 $runs
        Invoke-Experiment SR 8 $loss 0 $runs
        Invoke-Experiment SR 32 $loss 0 $runs
    }
    Invoke-Experiment SAW 1 '0.05' 10
    Invoke-Experiment GBN 32 '0.05' 10
    Invoke-Experiment SR 32 '0.05' 10
)
Save-Results 'resultatsMissing.csv' $rows
