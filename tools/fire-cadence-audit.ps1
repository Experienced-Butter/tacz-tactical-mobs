# Offline archive analysis, Windows PowerShell 5.1 / PowerShell 7. No data writes.
param([ValidateSet('summary','detail','members','group','context','stages')][string]$Mode='summary',
      [int[]]$Rounds=@(73,74,75,78,79,80,81),[int]$Start=-1,[int]$End=-1,
      [string]$Events='TEAM_PHASE|CQB_.*|WOUNDED_RETREAT|LAST_SURVIVOR.*|SIGHT|TARGET|FORWARD_HOLD|STRONGPOINT_WAIT|SUPPORT_STATION_RUN|TEAM_RECOVERY|MOVE_MODE|TEAM_ASSIGN|DEATH',
      [int]$Limit=1)
$ErrorActionPreference='Stop'
function Check($value,$msg){if(!$value){throw "r${num}: $msg"}}
function Hist($values,$limit=100){
    $counter=@{};foreach($v in $values){$counter["$v"]++}
    ($counter.GetEnumerator() | Sort-Object @{Expression='Value';Descending=$true},Name | Select-Object -First $limit | ForEach-Object {"$($_.Key):$($_.Value)"}) -join ','
}
function Pct($value,$total){if($total -gt 0){[math]::Round(100*$value/$total,2)}else{'-'}}
function Dist($values){
    $v=@($values | Sort-Object);$count=$v.Count
    if(!$count){return '-'}
    $mid=($v[[int][math]::Floor(($count-1)/2)]+$v[[int][math]::Floor($count/2)])/2
    "$mid/$($v[[int][math]::Ceiling($count*.9)-1])/$($v[-1])"
}
function Gaps($times,$lo,$hi){
    $last=$lo-1
    foreach($z in (@($times | Where-Object {$_ -ge $lo -and $_ -le $hi} | Sort-Object -Unique)+@(($hi+1)))){
        if($z -gt $last+1){[pscustomobject]@{n=$z-$last-1;a=$last+1;b=$z-1}}
        $last=$z
    }
}
function SumN($gs){$n=0;foreach($g in $gs){$n+=$g.n};$n}
function Win($gs,$len,$width){
    $total=$len-$width+1;$miss=0
    foreach($g in $gs){$miss+=[math]::Max(0,$g.n-$width+1)}
    Pct ($total-$miss) $total
}
function Segment($lo,$hi){
    $shots=@($ok | Where-Object {$_.t -ge $lo -and $_.t -le $hi});$rc=@($shots | Where-Object side -eq R).Count
    $gs=@(Gaps $shots.t $lo $hi);$len=$hi-$lo+1
    "${lo}-${hi}=${rc}+$($shots.Count-$rc)@$($len-(SumN $gs))/$len($(Win $gs $len 20)%)"
}
function Field($rows,$key){foreach($r in $rows){if($r.ContainsKey($key)){$r[$key]}else{'?'}}}
function Reason($rd,$limit=100){Hist @((Field $rd reasons) -split '\|') $limit}
function Prop($rows,$keys){($keys.Split(' ') | ForEach-Object {"$_=$(Hist (Field $rows $_))"}) -join ' '}
function Slice($rows,$key,$value){foreach($r in $rows){if($r[$key] -eq $value){$r}}}
$totalT=0;$personT=0;$tailT=0;$tailPt=0;$tailShots=0;$allOk=@();$allRd=@();$allP=@();$allTrace=@()
foreach($num in $Rounds){
    $path=@(Get-ChildItem -Path "$PSScriptRoot/../docs/astra/visible-r$num-*.log" -File)
    Check ($path.Count -eq 1) 'archive must be unique'
    $data=[Collections.Generic.List[hashtable]]::new();$line=0
    foreach($text in [IO.File]::ReadLines($path[0].FullName)){
        $line++;$row=@{line=$line}
        foreach($pair in [regex]::Matches($text,'(?:^|\s)(\w+)=(\S+)')){$row[$pair.Groups[1].Value]=$pair.Groups[2].Value}
        if($row.event){$data.Add($row)}
    }
    $meta=@(Slice $data event ARENA_START);$fight=@(Slice $data event ARENA_FIGHT);$result=@(Slice $data event ARENA_RESULT)
    Check ($meta.Count -eq 1 -and $fight.Count -eq 1 -and $result.Count -eq 1) 'expected one start/fight/result'
    $meta=$meta[0];$fight=$fight[0];$res=$result[0];$origin=[int]$fight.tick;$T=[int]$res.ticks
    Check (([int]$res.tick-$origin) -eq $T) 'fight duration'
    $sides=@{};$sides[$res.redId]='R';$sides[$res.blueId]='B';$roster=@{};$dead=@{};$ev=@{}
    $rows=[Collections.Generic.List[hashtable]]::new()
    foreach($r in $data){
        if($r.line -le $fight.line -or $r.line -ge $res.line -or $r.arena -ne 'true' -or !$r.squad -or !$sides[$r.squad]){continue}
        $r.side=$sides[$r.squad];$r.t=[int]$r.tick-$origin
        Check ($r.t -ge 0 -and $r.t -le $T) "tick L$($r.line)"
        if($r.member -and $r.member -ne '-' -and $r.role -and $null -ne $r.slot -and !$roster[$r.member]){
            $roster[$r.member]=@{member=$r.member;side=$r.side;role=$r.role;slot=$r.slot;until=$T}
        }
        if($r.event -eq 'DEATH'){$dead[$r.member]=$r.t}
        if(!$ev.ContainsKey($r.event)){$ev[$r.event]=[Collections.Generic.List[hashtable]]::new()}
        $rows.Add($r);$ev[$r.event].Add($r)
    }
    $fire=@(Slice $rows event FIRE);$ok=@(Slice $fire result SUCCESS | Sort-Object {$_['t']});$rd=@(Slice $rows event TEAM_MEMBER_READINESS)
    $ts=@(Field $ok t);$a=$ts[0];$b=$ts[-1];$n=$b-$a+1
    $gs=@(Gaps $ts $a $b);$top=$gs | Sort-Object n -Descending | Select-Object -First 1
    $unique=@($ts | Sort-Object -Unique);$any=@($fire | Where-Object {$_.t -ge $a -and $_.t -le $b} | ForEach-Object {$_.t} | Sort-Object -Unique)
    $state=@($rows | Where-Object {$_.state -and $_.t -gt 0});$eng=@(Slice $state state ENGAGED)
    $contact=@($rows | Where-Object {$_.t -gt 0 -and $_.event -in 'TARGET','SIGHT','FIRE'})[0].t
    $deaths=@($dead.Values | Sort-Object);$first=$deaths[0];$pt=0;$st=@();$cut=$T
    if($dead.Count -ge $roster.Count-4){$cut=$deaths[$roster.Count-5]}
    foreach($p in $roster.Values){
        if($dead.ContainsKey($p.member)){$p.until=$dead[$p.member]}
        $pt+=$p.until;$tailPt+=[math]::Max(0,$p.until-$cut)
    }
    foreach($side in 'red','blue'){
        $s=$side.Substring(0,1).ToUpper();$team=@(Slice $roster.Values side $s);$so=@(Slice $ok side $s)
        Check ($team.Count -eq $meta[$side+'Roles'].Split(',').Count) "$s roster $($team.Count)"
        Check (@($team | Where-Object {!$dead.ContainsKey($_.member)}).Count -eq [int]$res[$side+'Alive']) "$s survivors"
        Check ($so.Count -eq [int]$res[$side+'Shots']) "$s shots $($so.Count) vs $($res[$side+'Shots']); $(Hist (Field $fire result))"
        $st+=@(Field $so t | Sort-Object -Unique).Count
    }
    Check ($a -gt 0 -and (SumN $gs)+$unique.Count -eq $n) 'tick partition'
    foreach($r in $ok+$rd){Check ($roster[$r.member].until -ge $r.t) "dead/unknown member L$($r.line)"}
    foreach($r in $rd){
        $r.victory=$res.winner[0].ToString() -eq $r.side;$r.survived=!$dead.ContainsKey($r.member);$r.quiet=$false
        foreach($g in $gs){if($g.n -gt 80 -and $g.a -le $r.t -and $g.b -ge $r.t){$r.quiet=$true;break}}
    }
    $totalT+=$T;$personT+=$pt;$tailT+=$T-$cut;$tailShots+=@($ts | Where-Object {$_ -gt $cut}).Count
    $allOk+=$ok;$allRd+=$rd;$allP+=@($roster.Values);$allTrace+=@(Slice $rows event TEAM_DECISION_TRACE)
    if($Mode -eq 'summary'){
        $diff=for($i=1;$i -lt $ts.Count;$i++){$ts[$i]-$ts[$i-1]}
        $sizes=foreach($z in $unique){@($ts -eq $z).Count}
        $windows=foreach($w in 1,10,20,40){Win $gs $n $w}
        $thresholds=foreach($k in 20,40,80){@($gs | Where-Object n -gt $k).Count}
        "r$num $origin T=$T $($res.winner) S/H/R=$($res.redShots)+$($res.blueShots)/$($res.redHits)+$($res.blueHits)/$($res.redReloads)+$($res.blueReloads) contact=$contact eng=$($eng[0].t)-$($eng[-1].t) $($eng.Count)/$($state.Count) t=$(@(Field $eng t | Sort-Object -Unique).Count)/$(@(Field $state t | Sort-Object -Unique).Count) F=$a..$b n=$n ok/any/R/B=$($unique.Count)/$($any.Count)/$($st -join '/') win%=$windows T20=$(Win (Gaps $ts 1 $T) $T 20) perTick=$(Hist $sizes) d=$([string](Dist $diff)) gaps=$thresholds max=$($top.n)@$($top.a)-$($top.b) sum80=$(SumN ($gs | Where-Object n -gt 80))"
        " death $(Segment $a $first) $(Segment ($first+1) $T) pt=$pt tailCut=$cut roles=$(Hist (Field $ok role)) results=$(Hist (Field $fire result))"
    }
    if($Mode -eq 'detail'){
        "r$num events=$(Hist (Field $rows event))"
        "gaps>20 $(($gs | Where-Object n -gt 20 | ForEach-Object {"$($_.a)-$($_.b)"}) -join ' ')"
        "deaths $(($ev.DEATH | ForEach-Object {"$($_.t):$($_.side)$($_.slot)"}) -join ' ')"
        "trace=$(Hist (Field $ev.TEAM_DECISION_TRACE reason))"
        Prop $ok 'intent aimSource walking wounded adsReady suppress visibleTarget weapon burst'
        "phases $(($ev.TEAM_PHASE | ForEach-Object {"$($_.t)$($_.side):$($_.to)$($_.phase)"}) -join ' ')"
        $lengths=@();$waits=@();$inner=@()
        foreach($m in $roster.Keys){
            $len=0;$prev=$null
            foreach($r in (Slice $ok member $m)){
                if($len -and [int]$r.burst -le [int]$prev.burst){$waits+=$r.t-$prev.t;$lengths+=$len;$len=0}
                if($len){$inner+=$r.t-$prev.t}
                $len++;$prev=$r
            }
            if($len){$lengths+=$len}
        }
        "burst length=$(Hist $lengths) within=$(Dist $inner) between=$(Dist $waits)"
    }
    if($Mode -eq 'members'){
        "r$num sideSlot member role gun death/S shots preDeath tCount first:last longestQuiet(n,start,end) samples minAmmo fit ready directOut needAim needPose"
        foreach($p in ($roster.Values | Sort-Object { $_.side+$_.slot })){
            $m=$p.member;$shots=@(Slice $ok member $m);$samples=@(Slice $rd member $m);$ft=@(Field $shots t | Sort-Object -Unique)
            $gun=@(@(Field $samples gunId)+@(Field $shots weapon) | Sort-Object -Unique) -join ','
            $lg=Gaps $ft $contact $p.until | Sort-Object n -Descending | Select-Object -First 1
            $ammo=@(Field $samples rounds | ForEach-Object {[int]$_} | Sort-Object)[0];$d='S';if($dead.ContainsKey($m)){$d=$dead[$m]}
            $tags=(Field $samples reasons) -split '\|';$counts=foreach($k in 'DIRECT_OUTOFRANGE','NEED_AIM','NEED_POSE'){@($tags -eq $k).Count}
            "$($p.side)$($p.slot) $m $($p.role) $gun $d $($shots.Count) $(@($shots | Where-Object {$_.t -le $first}).Count) $($ft.Count) $($ft[0]):$($ft[-1]) $($lg.n),$($lg.a),$($lg.b) $($samples.Count) $ammo $(@(Slice $samples fit true).Count) $(@(Slice $samples ready true).Count) $counts"
        }
    }
    if($Mode -eq 'stages'){
        $lo=1;"r$num"
        foreach($hi in (@($deaths)+@($T) | Sort-Object -Unique)){Segment $lo $hi;$lo=$hi+1}
    }
    if($Mode -eq 'context'){
        $lo=$Start;$hi=$End;if($hi -lt 0){$hi=$T};if($lo -lt 0){$lo=$top.a;$hi=$top.b}
        $focus=@($rows | Where-Object {$_.t -ge $lo -and $_.t -le $hi});$samples=@(Slice $focus event TEAM_MEMBER_READINESS)
        "r$num $(Segment $lo $hi) $(Hist (Field $focus event) 16)"
        "rd=$($samples.Count) $(Reason $samples) trace=$(Hist (Field (Slice $focus event TEAM_DECISION_TRACE) reason))"
        $hits=@($focus | Where-Object {$_.event -match "^($Events)$"});$seen=@{};$last=@{}
        foreach($r in $hits){$last[$r.event+$r.side]=$r.line}
        foreach($r in $hits){
            $key=$r.event+$r.side;$seen[$key]++;if($seen[$key] -gt $Limit -and $last[$key] -ne $r.line){continue}
            $fields=foreach($k in 'member from to pos goal report phase reason focus status target targetDist distance duty direct area rounds fit ready reasons'.Split(' ')){if($r.ContainsKey($k)){"$k=$($r[$k])"}}
            "L$($r.line) $($r.t) $($r.side)$($r.slot) $($r.event) $fields"
        }
    }
}
if($Mode -eq 'group'){
    "r$Rounds T=$totalT shots=$($allOk.Count) people=$($allP.Count) pt=$personT /1kT=$([math]::Round(1000*$allOk.Count/$totalT,3)) /1kpt=$([math]::Round(1000*$allOk.Count/$personT,3)) <=4 T=$tailT shots=$tailShots pt=$tailPt"
    Prop $allOk 'intent aimSource walking wounded adsReady suppress visibleTarget weapon'
    foreach($role in (Field $allP role | Sort-Object -Unique)){
        $ps=@(Slice $allP role $role);$samples=@(Slice $allRd role $role);$pt=0;foreach($p in $ps){$pt+=$p.until}
        "$role $($ps.Count) pt=$pt shots=$(@(Slice $allOk role $role).Count) rd=$($samples.Count) $(Reason $samples 9)"
    }
    "all rd=$($allRd.Count) $(Reason $allRd)"
    foreach($k in 'victory','survived','live','quiet'){
        foreach($flag in 'True','False'){
            $samples=@($allRd | Where-Object {"$($_[$k])" -eq $flag});$nReasons=7;if($k -eq 'quiet'){$nReasons=18}
            "$k=$flag $($samples.Count) $(Reason $samples $nReasons)"
        }
    }
    Prop $allRd 'fit ready live canFire reload warning direct area draftDuty'
    "trace $(Hist (Field $allTrace reason))"
}
