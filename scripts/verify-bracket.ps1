param(
    [string]$BaseUrl = 'http://localhost:18081',
    [Parameter(Mandatory=$true)][string]$AdminEmail,
    [Parameter(Mandatory=$true)][string]$AdminPassword,
    [string]$FixtureDatabaseContainer,
    [string]$FixtureDatabaseName = 'table_tennis_curl_test'
)
$ErrorActionPreference = 'Stop'
$work = Join-Path ([IO.Path]::GetTempPath()) ('tt-bracket-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $work | Out-Null
function Call-Api($Method, $Path, $Body, $Token, $Expected) {
    $response = Join-Path $work 'response.json'
    $curlArgs = @('-sS', '-X', $Method, "$BaseUrl$Path", '-o', $response, '-w', '%{http_code}')
    if ($Token) { $curlArgs += @('-H', "Authorization: Bearer $Token") }
    if ($null -ne $Body) {
        $inputFile = Join-Path $work 'request.json'
        [IO.File]::WriteAllText($inputFile, ($Body | ConvertTo-Json -Depth 12 -Compress), [Text.UTF8Encoding]::new($false))
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', "@$inputFile")
    }
    $code = & curl.exe @curlArgs
    if ($LASTEXITCODE -ne 0 -or [int]$code -ne $Expected) { throw "$Method $Path returned $code; expected $Expected. $(Get-Content $response -Raw)" }
    Write-Host "$Method $Path -> $code"
    return (Get-Content $response -Raw | ConvertFrom-Json).data
}
$token = $null; $tp = $null; $finalized = $false
try {
    $token = (Call-Api POST '/api/v1/auth/login' @{email=$AdminEmail;password=$AdminPassword} '' 200).accessToken
    $suffix = [guid]::NewGuid().ToString('N').Substring(0,8)
    $players = @()
    foreach ($number in 1..4) {
        $players += Call-Api POST '/api/v1/auth/signup' @{email="semi$number.$suffix@test.com";password='BracketSmoke123!';userName="Semi$number";realName="Semi$number"} '' 201
    }
    $year = [int](Get-Date -Format yyyy)
    $t = Call-Api POST '/api/v1/tournaments' @{tournamentYear=$year;tournamentName="Bracket-$suffix";startDate="$year-10-01";endDate="$year-10-02"} $token 201
    $tp = "/api/v1/tournaments/$year/$($t.tournamentId)"
    foreach ($player in $players) { $null = Call-Api POST "$tp/participants" @{userId=$player.userId} $token 201 }
    $settings = @{competitionName='Finals';competitionType='SINGLE_ELIMINATION';matchFormat='SINGLES';competitionOrder=1;hasGroups='N';status='SCHEDULED'}
    $c = Call-Api POST "$tp/competitions" $settings $token 201
    $cp = "/api/v1/competitions/$($c.competitionId)"
    $seeds = @($players | ForEach-Object { ,@([int]$_.userId) })
    $tree = @(Call-Api POST "$cp/bracket/generate" @{seeds=$seeds} $token 201)
    $semis = $tree[0].matches; $finalId = $tree[1].matches[0].matchId
    $sets = @{sets=@(@{setNumber=1;sideAPoint=11;sideBPoint=8},@{setNumber=2;sideAPoint=11;sideBPoint=7},@{setNumber=3;sideAPoint=11;sideBPoint=6})}
    $winners = @()
    foreach ($semi in $semis) {
        $completed = Call-Api POST "/api/v1/matches/$($semi.matchId)/sets" $sets $token 201
        $winner = @($completed.participants | Where-Object side -eq 'SIDE_A')[0].userId
        $winners += $winner
        Write-Host "Semifinal $($semi.matchId): COMPLETED, winner=$winner, nextMatchId=$($completed.nextMatchId), nextMatchSlot=$($completed.nextMatchSlot)"
    }
    $final = Call-Api GET "/api/v1/matches/$finalId" $null '' 200
    if ($final.participants.Count -ne 2 -or $final.participants[0].userId -ne $winners[0] -or $final.participants[1].userId -ne $winners[1]) { throw 'Finalists do not match semifinal winners.' }
    Write-Host "Verified final $finalId : SIDE_A=$($winners[0]), SIDE_B=$($winners[1])"
    $completedFinal = Call-Api POST "/api/v1/matches/$finalId/sets" $sets $token 201
    $settings.status = 'COMPLETED'; $null = Call-Api PUT $cp $settings $token 200
    $report = Call-Api POST "$tp/finalize" $null $token 200; $finalized = $true
    if ($report.champions[0] -ne $winners[0] -or $report.completedMatches -ne 3) { throw 'Final report is inconsistent.' }
    $null = Call-Api PUT "/api/v1/matches/$finalId/sets/$($completedFinal.sets[0].setId)" @{setNumber=1;sideAPoint=11;sideBPoint=9} $token 409
    Write-Host "Verified tournament $($t.tournamentId): finalized=Y, champion=$($report.champions[0]), completedMatches=3, score update=409"
    $null = Call-Api POST "$tp/unfinalize" @{reason='Continue isolated scenario verification'} $token 200
    $finalized = $false

    $groupSettings = @{competitionName='Group lock';competitionType='GROUP_STAGE';matchFormat='SINGLES';competitionOrder=2;hasGroups='Y';playersPerGroup=4;status='SCHEDULED'}
    $groupStage = Call-Api POST "$tp/competitions" $groupSettings $token 201
    $group = Call-Api POST "/api/v1/competitions/$($groupStage.competitionId)/groups" @{groupName='A'} $token 201
    $gp = "/api/v1/groups/$($group.groupId)"
    foreach ($player in $players[0..1]) { $null = Call-Api POST "$gp/participants" @{userId=$player.userId} $token 201 }
    $lineup = @(@{userId=$players[0].userId;side='SIDE_A';participantOrder=1},@{userId=$players[1].userId;side='SIDE_B';participantOrder=1})
    $groupMatch = Call-Api POST '/api/v1/matches' @{competitionId=$groupStage.competitionId;groupId=$group.groupId;matchRound=0;participants=$lineup} $token 201
    $gmp = "/api/v1/matches/$($groupMatch.matchId)"
    $groupScore = Call-Api POST "$gmp/sets" $sets $token 201
    $null = Call-Api POST "$gp/finalize" @{} $token 200
    $null = Call-Api PUT "$gmp/sets/$($groupScore.sets[0].setId)" @{setNumber=1;sideAPoint=11;sideBPoint=9} $token 409
    $null = Call-Api PUT $gp @{groupName='Blocked rename'} $token 409
    $null = Call-Api DELETE $gmp $null $token 409
    Write-Host "Verified group $($group.groupId): finalized=Y, score update/group update/match delete=409"
    $null = Call-Api POST "$gp/unfinalize" @{reason='Verify group unlock'} $token 200
    $null = Call-Api PUT "$gmp/sets/$($groupScore.sets[0].setId)" @{setNumber=1;sideAPoint=11;sideBPoint=9} $token 200

    $settings.status = 'SCHEDULED'; $settings.competitionOrder = 3; $settings.competitionName = 'Generated BYE'
    $byeStage = Call-Api POST "$tp/competitions" $settings $token 201
    $byeTree = @(Call-Api POST "/api/v1/competitions/$($byeStage.competitionId)/bracket/generate" @{seeds=@($seeds[0],$seeds[1],$seeds[2])} $token 201)
    $bye = $byeTree[0].matches[0]; $byeFinal = $byeTree[1].matches[0]
    if ($bye.isBye -ne 'Y' -or $bye.status -ne 'COMPLETED' -or !$bye.completedAt -or $byeFinal.participants.Count -ne 1 -or $byeFinal.participants[0].userId -ne $players[0].userId) { throw 'Generated BYE did not immediately complete and advance.' }
    Write-Host "Verified generated BYE $($bye.matchId): COMPLETED immediately, winner=$($players[0].userId), advanced to final $($byeFinal.matchId)"
    $byeCheck = Call-Api GET "/api/v1/matches/$($bye.matchId)" $null '' 200
    $null = Call-Api POST "/api/v1/matches/$($byeTree[0].matches[1].matchId)/walkover" @{winnerSide='SIDE_B';reason='WO'} $token 200
    $filled = Call-Api GET "/api/v1/matches/$($byeFinal.matchId)" $null '' 200
    if ($filled.participants.Count -ne 2) { throw 'BYE and walkover winners did not fill final.' }

    if ($FixtureDatabaseContainer) {
        if ($FixtureDatabaseName -ne 'table_tennis_curl_test') { throw 'Cascade fixture requires the isolated curl database.' }
        if ($FixtureDatabaseContainer -notmatch '^tt-phase1-tests-test-postgres-[0-9]+$') { throw 'Cascade fixture is restricted to the isolated tt-phase1-tests database.' }
        $settings.competitionOrder = 4; $settings.competitionName = 'Cascade fixture'
        $cascadeStage = Call-Api POST "$tp/competitions" $settings $token 201
        $source = Call-Api POST '/api/v1/matches' @{competitionId=$cascadeStage.competitionId;matchRound=1;participants=$lineup} $token 201
        # Consecutive BYEs cannot occur in the minimal generated bracket. Prepare only that edge-case topology in the isolated DB.
        $fixtureSql = @'
WITH last_match AS (
  INSERT INTO "match"(competition_id,match_round,status,is_bye) VALUES ({0},4,'SCHEDULED','N') RETURNING match_id
), second_bye AS (
  INSERT INTO "match"(competition_id,match_round,status,is_bye,next_match_id,next_match_slot)
  SELECT {0},3,'SCHEDULED','Y',match_id,'SIDE_A' FROM last_match RETURNING match_id
), first_bye AS (
  INSERT INTO "match"(competition_id,match_round,status,is_bye,next_match_id,next_match_slot)
  SELECT {0},2,'SCHEDULED','Y',match_id,'SIDE_A' FROM second_bye RETURNING match_id
), linked AS (
  UPDATE "match" SET next_match_id=(SELECT match_id FROM first_bye), next_match_slot='SIDE_A' WHERE match_id={1} RETURNING match_id
)
SELECT json_build_object('first',(SELECT match_id FROM first_bye),'second',(SELECT match_id FROM second_bye),'final',(SELECT match_id FROM last_match)) FROM linked;
'@
        $fixtureSql = $fixtureSql -f [int]$cascadeStage.competitionId,[int]$source.matchId
        $fixtureOutput = $fixtureSql | docker exec -i $FixtureDatabaseContainer psql -U test -d $FixtureDatabaseName -v ON_ERROR_STOP=1 -At
        if ($LASTEXITCODE -ne 0) { throw 'Could not prepare isolated BYE chain.' }
        $chain = $fixtureOutput | ConvertFrom-Json
        $null = Call-Api POST "/api/v1/matches/$($source.matchId)/walkover" @{winnerSide='SIDE_A';reason='RET'} $token 200
        foreach ($id in @($chain.first,$chain.second)) {
            $hop = Call-Api GET "/api/v1/matches/$id" $null '' 200
            if ($hop.status -ne 'COMPLETED' -or $hop.isBye -ne 'Y' -or $hop.participants[0].userId -ne $players[0].userId) { throw "BYE cascade failed at match $id" }
        }
        $last = Call-Api GET "/api/v1/matches/$($chain.final)" $null '' 200
        if ($last.participants.Count -ne 1 -or $last.participants[0].userId -ne $players[0].userId) { throw 'Cascade did not reach its final destination.' }
        Write-Host "Verified HTTP-triggered cascade: $($source.matchId) WALKOVER -> $($chain.first) BYE COMPLETED -> $($chain.second) BYE COMPLETED -> $($chain.final) assigned winner=$($players[0].userId)"
    }
} finally {
    try {
        if ($finalized) { $null = Call-Api POST "$tp/unfinalize" @{reason='Completed isolated curl verification'} $token 200 }
        if ($tp) { $null = Call-Api DELETE $tp $null $token 200 }
    } finally {
        foreach ($file in @('request.json','response.json')) { Remove-Item -LiteralPath (Join-Path $work $file) -ErrorAction SilentlyContinue }
        Remove-Item -LiteralPath $work -ErrorAction SilentlyContinue
    }
}