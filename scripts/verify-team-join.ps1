param([string]$BaseUrl = 'http://localhost:18080')
$ErrorActionPreference = 'Stop'
$work = Join-Path ([System.IO.Path]::GetTempPath()) ('tt-join-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $work | Out-Null
function Call-Api($Method, $Path, $Body, $Token, $Expected) {
    $response = Join-Path $work 'response.json'
    $curlArgs = @('-sS', '-X', $Method, "$BaseUrl$Path", '-o', $response, '-w', '%{http_code}')
    if ($Token) { $curlArgs += @('-H', "Authorization: Bearer $Token") }
    if ($null -ne $Body) {
        $inputFile = Join-Path $work 'request.json'
        [IO.File]::WriteAllText($inputFile, ($Body | ConvertTo-Json -Compress), [Text.UTF8Encoding]::new($false))
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', "@$inputFile")
    }
    $code = & curl.exe @curlArgs
    if ($LASTEXITCODE -ne 0 -or [int]$code -ne $Expected) {
        throw "$Method $Path returned $code; expected $Expected. $(Get-Content $response -Raw)"
    }
    Write-Host "$Method $Path -> $code"
    return (Get-Content $response -Raw | ConvertFrom-Json).data
}
try {
    $suffix = [guid]::NewGuid().ToString('N').Substring(0, 8)
    $tokens = @()
    foreach ($name in @('captain', 'applicant')) {
        $email = "$name.$suffix@test.com"
        $null = Call-Api POST '/api/v1/auth/signup' @{email=$email; password='SmokePass123!'; userName=$name; realName=$name} '' 201
        $login = Call-Api POST '/api/v1/auth/login' @{email=$email; password='SmokePass123!'} '' 200
        $tokens += $login.accessToken
    }
    $team = Call-Api POST '/api/v1/teams' @{teamName="Smoke-$suffix"; teamType='CLUB'} $tokens[0] 201
    $path = "/api/v1/teams/$($team.teamId)"
    $request = Call-Api POST "$path/join-requests" @{message='Please let me join.'} $tokens[1] 201
    $null = Call-Api POST "$path/join-requests" @{} $tokens[1] 409
    $pending = @(Call-Api GET "$path/join-requests?status=PENDING" $null $tokens[0] 200)
    if ($pending.Count -ne 1) { throw 'Expected one pending request.' }
    $approved = Call-Api PUT "$path/join-requests/$($request.requestId)" @{status='APPROVED'} $tokens[0] 200
    if ($approved.status -ne 'APPROVED' -or !$approved.reviewedAt) { throw 'Approval was not persisted.' }
    $detail = Call-Api GET $path $null '' 200
    $joined = @($detail.members | Where-Object { $_.id.userId -eq $request.userId -and $_.role -eq 'MEMBER' })
    if ($detail.members.Count -ne 2 -or $joined.Count -ne 1) { throw 'Approved applicant is missing from the member list.' }
    Write-Host "Verified teamId=$($team.teamId), requestId=$($request.requestId), userId=$($request.userId), role=MEMBER, memberCount=2"
    $null = Call-Api DELETE $path $null $tokens[0] 200
} finally {
    # Only remove the three files created by this script; leave other temporary files alone.
    foreach ($file in @('request.json', 'response.json')) {
        Remove-Item -LiteralPath (Join-Path $work $file) -ErrorAction SilentlyContinue
    }
    Remove-Item -LiteralPath $work -ErrorAction SilentlyContinue
}
