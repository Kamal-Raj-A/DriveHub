# PowerShell 7. Send Maven coordinates only, excluding local application artifacts.
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '../backend')
try {
    if ($IsWindows) {
        .\mvnw.cmd -B -ntp dependency:tree '-Dscope=runtime' '-DoutputType=json' '-DoutputFile=target/runtime.json'
    } else {
        sh ./mvnw -B -ntp dependency:tree '-Dscope=runtime' '-DoutputType=json' '-DoutputFile=target/runtime.json'
    }
    if ($LASTEXITCODE) { throw 'Dependency resolution failed' }
    $libraries = @{}
    function Add-RuntimePackage($entry) {
        if (!$entry.groupId.StartsWith('com.drivehub')) {
            $libraries["$($entry.groupId):$($entry.artifactId)"] = $entry.version
        }
        foreach ($child in $entry.children) { Add-RuntimePackage $child }
    }
    Add-RuntimePackage (Get-Content -Raw target/runtime.json | ConvertFrom-Json)
    $queries = @($libraries.GetEnumerator() | ForEach-Object {
        @{ package = @{ name = $_.Key; ecosystem = 'Maven' }; version = $_.Value }
    })
    $result = Invoke-RestMethod -Method Post -Uri https://api.osv.dev/v1/querybatch -ContentType application/json -Body (@{queries=$queries} | ConvertTo-Json -Depth 6)
    if ($result.results.Count -ne $queries.Count) { throw 'Incomplete OSV response' }
    "Runtime coordinates checked: $($queries.Count)"
    for ($i=0; $i -lt $queries.Count; $i++) {
        if ($result.results[$i].next_page_token) { throw 'Additional advisory pages require inspection' }
        foreach ($advisory in $result.results[$i].vulns) {
            "$($queries[$i].package.name) $($queries[$i].version) $($advisory.id)"
        }
    }
} finally { Pop-Location }
