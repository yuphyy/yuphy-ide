# Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
$ErrorActionPreference = 'Stop'
$folder = [Environment]::CurrentDirectory
$outputFile = [IO.Path]::Combine($folder, 'exporting.pdf')
$wordFile = [IO.Path]::Combine($folder, 'document.docx')
$slidesFile = [IO.Path]::Combine($folder, 'document.pptx')
$word = [IO.File]::Exists($wordFile)
$application = $null
$collection = $null
$document = $null
$owned = $false
$exported = $false
$noSave = 0
try {
    if ($word) {
        $application = New-Object -ComObject Word.Application
        $collection = $application.Documents
        if ($application.Visible -or $collection.Count -ne 0) { throw 'Busy' }
        $owned = $true
        $application.DisplayAlerts = 0
    } else {
        $application = New-Object -ComObject PowerPoint.Application
        $collection = $application.Presentations
    }
    $security = $application.AutomationSecurity
    try {
        $application.AutomationSecurity = 3
        if ($word) {
            $document = $collection.Open($wordFile, $false, $true, $false)
        } else {
            $document = $collection.Open($slidesFile, -1, 0, 0)
        }
    } finally {
        $application.AutomationSecurity = $security
    }
    if ($word) {
        $document.ExportAsFixedFormat($outputFile, 17, $false)
    } else {
        $document.SaveCopyAs($outputFile, 32)
    }
    $exported = $true
} finally {
    try {
        if ($null -ne $document) {
            if ($word) { $document.Close([ref]$noSave) } else { $document.Close() }
        }
        if ($exported) {
            # Release the private folder before publishing. Quitting Office can take seconds.
            [Environment]::CurrentDirectory = [IO.Path]::GetDirectoryName($folder)
            [IO.File]::Move($outputFile, [IO.Path]::Combine($folder, 'document.pdf'))
        }
    } finally {
        # PowerPoint can share the user's running instance.
        if ($owned -and !$application.Visible -and $collection.Count -eq 0) { $application.Quit([ref]$noSave) }
        foreach ($item in @($document, $collection, $application)) {
            if ($null -ne $item) { [void][Runtime.InteropServices.Marshal]::ReleaseComObject($item) }
        }
    }
}
