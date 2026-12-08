Param(
	[Parameter(HelpMessage="Name of the app")][string] $AppName = 'Cryptomator',
	[Parameter(HelpMessage="Glob pattern to identify the main jar")][string] $MainJarGlob = 'cryptomator-*',
	[Parameter(HelpMessage="Module- and main class path to start the app")][string] $ModuleAndMainClass = 'org.cryptomator.desktop/org.cryptomator.launcher.Cryptomator',
	[Parameter(HelpMessage="Windows upgrade uuid for the installer")][string] $UpgradeUUID = 'bda45523-42b1-4cae-9354-a45475ed4775',
	[Parameter(HelpMessage="Name of the vendor")][string] $Vendor = 'Skymatic GmbH',
	[Parameter(HelpMessage="Starting year for the copyright notice")][int] $CopyrightStartYear = 2016,
	[Parameter(HelpMessage="Help url")][string] $HelpUrl = 'https://cryptomator.org/contact/',
	[Parameter(HelpMessage="Update url")][string] $UpdateUrl = 'https://cryptomator.org/downloads/',
	[Parameter(HelpMessage="About url")][string] $AboutUrl = 'https://cryptomator.org',
	[Parameter(HelpMessage="Alias for localhost")][string] $LoopbackAlias = 'cryptomator-vault',
	[Parameter(HelpMessage="Clean up previous build artifacts")][switch] $Clean,
	[Parameter(HelpMessage="Build for ARM64 using the JavaFX jmods bundled in the JDK instead of downloading the x64 jmods")][switch] $Arm64
)

# ============================
# Function Definitions Section
# ============================

function Invoke-CommandWithExitCheck {
	param (
		[string]$Command,
		[string[]]$Arguments
	)

	& $Command @Arguments
	if ($LASTEXITCODE -ne 0) {
		Write-Error "Command '$Command' failed with exit code $LASTEXITCODE"
		exit $LASTEXITCODE
	}
}

function New-LicenseTemplate {
	param (
		[string]$Destination,
		[bool]$WithWinFsp
	)

	(Get-Content -Raw "$PSScriptRoot\..\common\licenseTemplate.template.ftl") `
		-replace '###FONT_NAME###', 'Segoe UI' `
		-replace '###FONT_SIZE###', '16' `
		-replace '###WITH_WINFSP###', $WithWinFsp.ToString().ToLower() `
		-replace '###COPYRIGHT_END_YEAR###', (Get-Date).Year `
		| Set-Content -NoNewline -Encoding ascii $Destination
}

function Main {

[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$ProgressPreference = 'SilentlyContinue' # disables Invoke-WebRequest's progress bar, which slows down downloads to a few bytes/s

# check preconditions
if ((Get-Command "git" -ErrorAction SilentlyContinue) -eq $null)
{
   Write-Error "Unable to find git.exe in your PATH (try: choco install git)"
   exit 1
}
if ((Get-Command 'wix' -ErrorAction SilentlyContinue) -eq $null)
{
   Write-Error 'Unable to find wix in your PATH (try: dotnet tool install --global wix --version 6.0.2)'
   exit 1
}
$wixExtensions = & wix.exe extension list --global | Out-String
if ($wixExtensions -notmatch 'WixToolset.UI.wixext') {
    Write-Error 'Wix UI extension missing. Please install it with: wix.exe extension add WixToolset.UI.wixext/6.0.2 --global)'
    exit 1
}
if ($wixExtensions -notmatch 'WixToolset.Util.wixext') {
    Write-Error 'Wix Util extension missing. Please install it with: wix.exe extension add WixToolset.Util.wixext/6.0.2 --global)'
    exit 1
}
if ($wixExtensions -notmatch 'WixToolset.BootstrapperApplications.wixext') {
    Write-Error 'Wix Bootstrapper extension missing. Please install it with: wix.exe extension add WixToolset.BootstrapperApplications.wixext/6.0.2 --global)'
    exit 1
}

$buildDir = Split-Path -Parent $PSCommandPath
$version = $(../../mvnw.cmd -f $buildDir/../../pom.xml help:evaluate -Dexpression="project.version" -q -DforceStdout)
$semVerNo = $version -replace '(\d+\.\d+\.\d+).*','$1'
$revisionNo = $(git rev-list --count HEAD)

Write-Host "`$version=$version"
Write-Host "`$semVerNo=$semVerNo"
Write-Host "`$revisionNo=$revisionNo"
Write-Host "`$buildDir=$buildDir"
Write-Host "`$Env:JAVA_HOME=$Env:JAVA_HOME"

$copyright = "(C) $CopyrightStartYear - $((Get-Date).Year) $Vendor"
$publishTimestamp = [DateTime]::UtcNow.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", [Globalization.CultureInfo]::InvariantCulture)

# compile
Invoke-CommandWithExitCheck -Command `
    "../../mvnw.cmd" -Arguments @("-B", "-f", "$buildDir/../../pom.xml", "clean", "package", "-DskipTests", "-Pwin")
Copy-Item "$buildDir\..\..\target\$MainJarGlob.jar" -Destination "$buildDir\..\..\target\mods"

# add runtime
$runtimeImagePath = '.\runtime'
if ($clean -and (Test-Path -Path $runtimeImagePath)) {
	Remove-Item -Path $runtimeImagePath -Force -Recurse
}

## jfx jmods: part of the ARM64 JDK, downloaded from Gluon for x64
if ($Arm64) {
	$javafxBaseJmod = Join-Path $Env:JAVA_HOME "jmods\javafx.base.jmod"
	if (!(Test-Path $javafxBaseJmod)) {
		Write-Error "JavaFX module not found in JDK. Please ensure a JDK with JavaFX (including jmods) is installed."
		exit 1
	}

	$jmodPaths = "$Env:JAVA_HOME/jmods"
} else {
	$javaFxVersion='25.0.5'
	$javaFxJmodsUrl = "https://download2.gluonhq.com/openjfx/${javaFxVersion}/openjfx-${javaFxVersion}_windows-x64_bin-jmods.zip"
	$javaFxJmodsSHA256 = '41c0361e1183852a3693c5d505ed4aa914bb4190e0adc51ae4db28812a48d2ae'
	$javaFxJmods = '.\resources\jfxJmods.zip'

	if( !(Test-Path -Path $javaFxJmods) ) {
		Write-Host "Downloading ${javaFxJmodsUrl}..."
		Invoke-WebRequest $javaFxJmodsUrl -OutFile $javaFxJmods # redirects are followed by default
	}

	$jmodsChecksumActual = $(Get-FileHash -Path $javaFxJmods -Algorithm SHA256).Hash.ToLower()
	if( $jmodsChecksumActual -ne $javaFxJmodsSHA256 ) {
		Write-Error "Checksum mismatch for jfxJmods.zip. Expected: $javaFxJmodsSHA256
	, actual: $jmodsChecksumActual"
		exit 1;
	}

	Expand-Archive -Path $javaFxJmods -Force -DestinationPath ".\resources\"
	Remove-Item -Recurse -Force -Path ".\resources\javafx-jmods" -ErrorAction Ignore
	Move-Item -Force -Path ".\resources\javafx-jmods-*" -Destination ".\resources\javafx-jmods" -ErrorAction Stop

	$jmodPaths="$buildDir/resources/javafx-jmods";
}

## create custom runtime
### check for JEP 493
if ((& "$Env:JAVA_HOME\bin\jlink" --help | Select-String -Pattern "Linking from run-time image enabled" -SimpleMatch | Measure-Object).Count -eq 0 ) {
	$jmodPaths="$Env:JAVA_HOME/jmods;" + $jmodPaths;
}

### create runtime
Invoke-CommandWithExitCheck -Command `
    "$Env:JAVA_HOME\bin\jlink" -Arguments @(
    "--verbose",
    "--output", "runtime",
    "--module-path", $jmodPaths,
    "--add-modules", "java.base,java.desktop,java.instrument,java.logging,java.naming,java.net.http,java.scripting,java.sql,java.xml,jdk.unsupported,jdk.accessibility,jdk.management.jfr,jdk.crypto.cryptoki,jdk.crypto.ec,jdk.crypto.mscapi,java.compiler,javafx.base,javafx.graphics,javafx.controls,javafx.fxml",
    "--strip-native-commands",
    "--no-header-files",
    "--no-man-pages",
    "--strip-debug",
    "--compress", "zip-0" #do not compress and use msi compression
    )

### remove distrusted CA certificates from runtime
Invoke-CommandWithExitCheck -Command `
    "$Env:JAVA_HOME\bin\java" -Arguments @("$buildDir\..\common\RemoveDistrustedCaCerts.java", "runtime\lib\security\cacerts")

### add missing UTF-8.zh fontconfig sequences so the AWT tray menu can render Chinese (#1474)
Invoke-CommandWithExitCheck -Command `
    "$Env:JAVA_HOME\bin\java" -Arguments @("$buildDir\AddChineseFontConfigSequences.java", "runtime")

$appPath = ".\$AppName"
if ($clean -and (Test-Path -Path $appPath)) {
	Remove-Item -Path $appPath -Force -Recurse
}


$javaOptions = @(
"--java-options", "--enable-native-access=javafx.graphics,org.cryptomator.frontend.fuse,org.cryptomator.jfuse.win,org.cryptomator.integrations.win,org.cryptomator.desktop"
"--java-options", "-Xss5m"
"--java-options", "-XX:-UseBASE64Intrinsics"
"--java-options", "-Xmx256m"
"--java-options", "-Dcryptomator.appVersion=`"$semVerNo`""
"--java-options", "-Dfile.encoding=`"utf-8`""
"--java-options", "-Djava.net.useSystemProxies=true"
"--java-options", "-Dcryptomator.logDir=`"@{localappdata}/$AppName`""
"--java-options", "-XX:ErrorFile=`"C:/cryptomator/cryptomator_crash.log`""
"--java-options", "-Dcryptomator.adminConfigPath=`"C:/ProgramData/$AppName/config.properties`""
"--java-options", "-Dcryptomator.settingsPath=`"@{appdata}/$AppName/settings.json;@{userhome}/AppData/Roaming/$AppName/settings.json`""
"--java-options", "-Dcryptomator.ipcSocketPath=`"@{localappdata}/$AppName/ipc.socket`""
"--java-options", "-Dcryptomator.p12Path=`"@{appdata}/$AppName/key.p12;@{userhome}/AppData/Roaming/$AppName/key.p12`""
"--java-options", "-Dcryptomator.mountPointsDir=`"@{userhome}/$AppName`""
"--java-options", "-Dcryptomator.loopbackAlias=`"$LoopbackAlias`""
"--java-options", "-Dcryptomator.integrationsWin.autoStartShellLinkName=`"$AppName`""
"--java-options", "-Dcryptomator.integrationsWin.keychainPaths=`"@{appdata}/$AppName/keychain.json;@{userhome}/AppData/Roaming/$AppName/keychain.json`""
"--java-options", "-Dcryptomator.integrationsWin.windowsHelloKeychainPaths=`"@{appdata}/$AppName/windowsHelloKeychain.json`""
"--java-options", "-Dcryptomator.showTrayIcon=true"
"--java-options", "-Dcryptomator.buildNumber=`"msi-$revisionNo`""
"--java-options", "-Dcryptomator.publishTimestamp=`"$publishTimestamp`""
"--java-options", "-Dcryptomator.disableUpdateCheck=false"
"--java-options", "-Dcryptomator.updateMechanism=org.cryptomator.windows.update.InstallerUpdateMechanism"
"--java-options", "-Dcryptomator.integrationsWin.updateDurableIdentityEku=1.3.6.1.4.1.311.97.986645502.209118791.449271898.355477593"
"--java-options", "-Dcryptomator.integrationsWin.updateRootCaThumbprint=F40042E2E5F7E8EF8189FED15519AECE42C3BFA2"
"--java-options", "-Dcryptomator.integrationsWin.updateHelperName=`"$AppName-updater.exe`""
"--java-options", "-Dcryptomator.hub.enableTrustOnFirstUse=true"
)


# create app dir
& "$Env:JAVA_HOME\bin\jpackage" `
	--verbose `
	--type app-image `
	--runtime-image runtime `
	--input ../../target/libs `
	--module-path ../../target/mods `
	--module $ModuleAndMainClass `
	--dest . `
	--name $AppName `
	--vendor $Vendor `
	--copyright $copyright `
	--app-version "$semVerNo.$revisionNo" `
	--resource-dir resources `
	--icon resources/$AppName.ico `
	--add-launcher "${AppName} (Debug)=$buildDir\debug-launcher.properties" `
	@javaOptions

if ($LASTEXITCODE -ne 0) {
    Write-Error "jpackage Appimage failed with exit code $LASTEXITCODE"
	return 1;
}

#Create RTF license for msi
New-LicenseTemplate -Destination "$buildDir\resources\licenseTemplate.ftl" -WithWinFsp $false
Invoke-CommandWithExitCheck -Command `
    "../../mvnw.cmd" -Arguments @("-B", "-f", "$buildDir/../../pom.xml", "license:add-third-party", `
    "-Dlicense.thirdPartyFilename=license.rtf", `
    "-Dlicense.fileTemplate=$buildDir\resources\licenseTemplate.ftl", `
    "-Dlicense.outputDirectory=$buildDir\resources\", `
    "-Dlicense.includedScopes=compile", `
    "-Dlicense.excludedGroups=^org\.cryptomator", `
    "-Dlicense.failOnMissing=true")

# patch app dir
Copy-Item "contrib\*" -Destination "$AppName"
attrib -r "$AppName\$AppName.exe"
attrib -r "$AppName\${AppName} (Debug).exe"

# download update helper (installed by resources/main.wxs as "$AppName-updater.exe")
$updateHelperVersion = '0.2.0'
$updateHelperArch = if ($Arm64) { 'arm64' } else { 'x64' }
$updateHelperHashes = @{
	'x64'   = '4fb5dcf649e25b221b4a55d59a84be216e6cda84a3afa1d0f11c592ae788c664' 
	'arm64' = '07e0a899b9ca5a38522c17235aeee823704147f1e5253d10c1c9e95483e6c989'
}
$updateHelperUrl = "https://github.com/cryptomator/win-updater/releases/download/${updateHelperVersion}/win-updater-${updateHelperArch}.exe"
$updateHelperPath = "$buildDir\resources\win-updater-${updateHelperArch}.exe"
Write-Host "Downloading ${updateHelperUrl}..."
Invoke-WebRequest $updateHelperUrl -OutFile $updateHelperPath # redirects are followed by default
$computedHash = $(Get-FileHash -Path $updateHelperPath -Algorithm SHA256).Hash.ToLower()
if ($computedHash -ne $updateHelperHashes[$updateHelperArch]) {
	Write-Error -Category InvalidData -CategoryActivity "Data integrity check failed" -Message @"
	Downloaded update helper does not match stored SHA256 checksum.
	Expected: $($updateHelperHashes[$updateHelperArch])
	Actual:   $computedHash
"@
	exit 1
}

# create .msi
$Env:JP_UPDATE_HELPER = $updateHelperPath
$Env:JP_WIXWIZARD_RESOURCES = "$buildDir\resources\"
$Env:JP_WIXWIZARD_RESOURCES_PROPERTIES_FORMAT = "${Env:JP_WIXWIZARD_RESOURCES}".Replace('\', '\\');
$Env:JP_WIXHELPER_DIR = ""

Get-Content .\resources\FAvaultFile.template.properties ` # Similar to envsubst
    | ForEach-Object { $ExecutionContext.InvokeCommand.ExpandString($_) } `
    | Out-File -FilePath .\resources\FAvaultFile.properties

Invoke-CommandWithExitCheck -Command `
    "$Env:JAVA_HOME\bin\jpackage" -Arguments @(
    "--verbose",
    "--type", "msi",
    "--win-upgrade-uuid", $UpgradeUUID,
    "--app-image", $AppName,
    "--dest", "installer",
    "--name", $AppName,
    "--vendor", $Vendor,
    "--copyright", $copyright,
    "--app-version", "$semVerNo.$revisionNo",
    "--win-menu",
    "--win-dir-chooser",
    "--win-shortcut-prompt",
    "--win-menu-group", $AppName,
    "--resource-dir", "resources",
    "--license-file", "resources/license.rtf",
    "--win-update-url", $UpdateUrl,
    "--about-url", $AboutUrl,
    "--file-associations", "resources/FAvaultFile.properties"
    )

#Create RTF license for bundle
New-LicenseTemplate -Destination "$buildDir\bundle\resources\licenseTemplate.ftl" -WithWinFsp $true
Invoke-CommandWithExitCheck -Command `
	"../../mvnw.cmd" -Arguments @("-B", "-f", "$buildDir/../../pom.xml", "license:add-third-party", `
	"-Dlicense.thirdPartyFilename=license.rtf", `
	"-Dlicense.fileTemplate=$buildDir\bundle\resources\licenseTemplate.ftl", `
	"-Dlicense.outputDirectory=$buildDir\bundle\resources\", `
	"-Dlicense.includedScopes=compile", `
	"-Dlicense.excludedGroups=^org\.cryptomator", `
	"-Dlicense.failOnMissing=true")

# download Winfsp
$winfspMsiUrl= 'https://github.com/winfsp/winfsp/releases/download/v2.2/winfsp-2.2.26323.msi'
$winfspMsiHash = '36CE01F9EEDBBE6842B7FB4BEDC79D7D4F71983E8ACEB6877B46A07B331C7E19'
Write-Host "Downloading ${winfspMsiUrl}..."
Invoke-WebRequest $winfspMsiUrl -OutFile ".\bundle\resources\winfsp.msi" # redirects are followed by default
$computedHash = $(Get-FileHash -Path '.\bundle\resources\winfsp.msi' -Algorithm SHA256).Hash
if (! $computedHash.Equals($winfspMsiHash)) {
	Write-Error -Category InvalidData -CategoryActivity "Data integrity check failed" -Message @"
	Downloaded Winfsp Installer does not match stored SHA256 checksum.
	Expected: $winfspMsiHash
	Actual:   $computedHash
"@
	exit 1
}

# download legacy-winfsp uninstaller
$winfspUninstallerUrl = 'https://github.com/cryptomator/winfsp-uninstaller/releases/download/1.0.0/winfsp-uninstaller.exe'
$winfspUninstallerHash = '34464ff2ffa4e609cbf12f4491ac7e2de4a1faf8b028db1745c9d0fb17976bc9'
Write-Host "Downloading ${winfspUninstallerUrl}..."
Invoke-WebRequest $winfspUninstallerUrl -OutFile ".\bundle\resources\winfsp-uninstaller.exe" # redirects are followed by default
$computedHash = $(Get-FileHash -Path '.\bundle\resources\winfsp-uninstaller.exe' -Algorithm SHA256).Hash.ToLower()
if ($computedHash -ne $winfspUninstallerHash) {
	Write-Error -Category InvalidData -CategoryActivity "Data integrity check failed" -Message @"
	Downloaded WinFsp uninstaller does not match stored SHA256 checksum.
	Expected: $winfspUninstallerHash
	Actual:   $computedHash
"@
	exit 1
}

# copy MSI to bundle resources
Copy-Item ".\installer\$AppName-*.msi" -Destination ".\bundle\resources\$AppName.msi" -Force

# create bundle including winfsp
Invoke-CommandWithExitCheck -Command `
    "wix" -Arguments @(
    "build",
    "-define", "BundleName=$AppName",
    "-define", "BundleVersion=$semVerNo.$revisionNo",
    "-define", "BundleVendor=$Vendor",
    "-define", "BundleCopyright=$copyright",
    "-define", "AboutUrl=$AboutUrl",
    "-define", "HelpUrl=$HelpUrl",
    "-define", "UpdateUrl=$UpdateUrl",
    "-ext", "WixToolset.Util.wixext",
    "-ext", "WixToolset.BootstrapperApplications.wixext",
    ".\bundle\bundleWithWinfsp.wxs",
    "-out", ".\installer\$AppName-Installer.exe"
)

Write-Host "Created EXE installer .\installer\$AppName-Installer.exe"
return 0;
}

# ============================
# Script Execution Starts Here
# ============================
if ($clean) {
	Write-Host "Cleaning up previous build artifacts..."
	Remove-Item -Path ".\runtime" -Force -Recurse -ErrorAction Ignore -ProgressAction SilentlyContinue
	Remove-Item -Path ".\$AppName" -Force -Recurse -ErrorAction Ignore -ProgressAction SilentlyContinue
	Remove-Item -Path ".\installer" -Force -Recurse -ErrorAction Ignore -ProgressAction SilentlyContinue
}
return Main

