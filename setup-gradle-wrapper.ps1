$ErrorActionPreference = "Stop"
$GradleVersion = "8.13"
$ToolsDir = Join-Path $env:LOCALAPPDATA "DaveCraft\Gradle"
$GradleHome = Join-Path $ToolsDir "gradle-$GradleVersion"
$ZipPath = Join-Path $ToolsDir "gradle-$GradleVersion-bin.zip"

# Prefer the JDK bundled with Android Studio when JAVA_HOME is not configured.
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    $Candidates = @(
        (Join-Path $env:ProgramFiles "Android\Android Studio\jbr"),
        (Join-Path $env:LOCALAPPDATA "Programs\Android Studio\jbr")
    )
    foreach ($Candidate in $Candidates) {
        if (Test-Path (Join-Path $Candidate "bin\java.exe")) {
            $env:JAVA_HOME = $Candidate
            break
        }
    }
}

if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    throw "JDK not found. Install Android Studio or set JAVA_HOME to a JDK 17 folder."
}

New-Item -ItemType Directory -Force -Path $ToolsDir | Out-Null

if (-not (Test-Path (Join-Path $GradleHome "bin\gradle.bat"))) {
    Write-Host "Downloading Gradle $GradleVersion..."
    Invoke-WebRequest "https://services.gradle.org/distributions/gradle-$GradleVersion-bin.zip" -OutFile $ZipPath
    Write-Host "Extracting Gradle..."
    Expand-Archive -Path $ZipPath -DestinationPath $ToolsDir -Force
}

$GradleBat = Join-Path $GradleHome "bin\gradle.bat"
Write-Host "Generating the official Gradle Wrapper files for DaveCraft..."
& $GradleBat wrapper --gradle-version $GradleVersion --distribution-type bin
if ($LASTEXITCODE -ne 0) {
    throw "Gradle Wrapper generation failed with exit code $LASTEXITCODE."
}
Write-Host "Done. Open this DaveCraft folder in Android Studio."
