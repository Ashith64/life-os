$ErrorActionPreference = 'Stop'

function Emit-Decision {
    param(
        [Parameter(Mandatory = $true)][string]$Decision,
        [string]$Reason = ""
    )
    $payload = if ($Reason) {
        @{ decision = $Decision; reason = $Reason }
    } else {
        @{ decision = $Decision }
    }
    $payload | ConvertTo-Json -Compress
}

try {
    $rawInput = [Console]::In.ReadToEnd()
    $cmd = ""

    if (-not [string]::IsNullOrWhiteSpace($rawInput)) {
        try {
            $json = $rawInput | ConvertFrom-Json
            if ($json.tool_input) {
                if ($json.tool_input.CommandLine) { $cmd = [string]$json.tool_input.CommandLine }
                elseif ($json.tool_input.command) { $cmd = [string]$json.tool_input.command }
            } elseif ($json.CommandLine) {
                $cmd = [string]$json.CommandLine
            } elseif ($json.command) {
                $cmd = [string]$json.command
            }
        } catch {
            [Console]::Error.WriteLine("guard-shell.ps1: failed to parse JSON input: $_")
            $cmd = $rawInput
        }
    }

    if ([string]::IsNullOrWhiteSpace($cmd)) {
        Emit-Decision -Decision "allow"
        exit 0
    }

    # 1. git push --force / -f
    if ($cmd -match '(?i)\bgit\s+push\b.*(\s--force\b|\s-f\b)') {
        Emit-Decision -Decision "deny" -Reason "Blocked destructive command: git push --force is not allowed."
        exit 0
    }

    # 2. git reset --hard
    if ($cmd -match '(?i)\bgit\s+reset\s+--hard\b') {
        Emit-Decision -Decision "deny" -Reason "Blocked destructive command: git reset --hard is not allowed."
        exit 0
    }

    # 3. Reading or copying *.jks or *.keystore
    if ($cmd -match '(?i)[^\s"''`]+\.(jks|keystore)\b' -or $cmd -match '(?i)\*\.(jks|keystore)\b') {
        Emit-Decision -Decision "deny" -Reason "Blocked secret access: reading or copying *.jks or *.keystore files is not allowed."
        exit 0
    }

    # 4. Piping curl / irm / iwr into a shell or iex
    if ($cmd -match '(?i)\b(curl|irm|invoke-restmethod|iwr|invoke-webrequest)\b.*\|\s*(sh|bash|zsh|cmd|powershell|pwsh|iex|invoke-expression)\b') {
        Emit-Decision -Decision "deny" -Reason "Blocked unsafe command: piping curl/irm into a shell is not allowed."
        exit 0
    }

    # 5. rm -rf or Remove-Item -Recurse outside build folders
    $isRmRf = ($cmd -match '(?i)\brm\s+.*-[a-z]*r[a-z]*f|\brm\s+.*-[a-z]*f[a-z]*r')
    $isRemoveRecurse = ($cmd -match '(?i)\b(Remove-Item|ri|del|erase|rd|rmdir)\b.*-Recurse\b')
    if ($isRmRf -or $isRemoveRecurse) {
        # Allow only if target clearly points to build / .gradle folders
        $targetsBuildOnly = ($cmd -match '(?i)(app[/\\])?build\b|\.gradle\b') -and ($cmd -notmatch '(?i)(^|\s)[/\\](\s|$)|(^|\s)\.\.[/\\]|d:\\life-os\s*$')
        if (-not $targetsBuildOnly) {
            Emit-Decision -Decision "deny" -Reason "Blocked destructive delete: rm -rf / Remove-Item -Recurse is only allowed on build or .gradle folders."
            exit 0
        }
    }

    Emit-Decision -Decision "allow"
    exit 0
} catch {
    [Console]::Error.WriteLine("guard-shell.ps1 unexpected error: $_")
    Emit-Decision -Decision "deny" -Reason "guard-shell.ps1 encountered an error; failing closed."
    exit 0
}
