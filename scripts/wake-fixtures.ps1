# Windows SAPI synthetic speech. Keep audio outside source control.
param([Parameter(Mandatory)][string]$OutputDirectory)
Add-Type -AssemblyName System.Speech
New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
$speaker=New-Object System.Speech.Synthesis.SpeechSynthesizer
$format=[System.Speech.AudioFormat.SpeechAudioFormatInfo]::new(16000,16,1)
try {
    foreach ($rate in -1,0,1,2) {
        $speaker.Rate=$rate
        foreach ($word in 'Mitra','Hey Mitra','meter','sugar','rice','hello','hey','Mira','milk','two kg rice','Mitra is here','Hey Siri','water','total','how much','Mister','bill','Mithun','hey friend','Neha','Hey Neha') {
            $file=Join-Path (Resolve-Path $OutputDirectory) "$rate-$word.raw"
            $output=[IO.File]::Create($file)
            try {
                $speaker.SetOutputToAudioStream($output,$format)
                $speaker.Speak($word)
            } finally {
                $speaker.SetOutputToNull()
                $output.Close()
            }
        }
    }
} finally { $speaker.Dispose() }
