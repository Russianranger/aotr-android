; A stand-in for the mod team's installer, for tools/try_launcher.py. It is made with the same tool,
; its parts have the same kind of names, and it puts made-up files where the real one puts the game.
; The files folder has to be there first: see the installer job in .github/workflows/build.yml.
;
; iscc made_up_installer.iss

[Setup]
AppId=Age of the Ring Standalone
AppName=Age of the Ring Standalone
AppVersion=0.0.1
DefaultDirName={sd}\AgeoftheRing
OutputDir=installer
OutputBaseFilename=AotR_Standalone_0.0.1_Installer
Compression=none
DiskSpanning=yes
SlicesPerDisk=2
DiskSliceSize=4000000

[Files]
Source: "files\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion; BeforeInstall: Wait

[Icons]
Name: "{autodesktop}\Age of the Ring Launcher"; Filename: "{app}\AotR_Launcher.exe"

[Registry]
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "StandalonePath"; ValueData: "{app}"
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "InstallPath"; ValueData: "{app}\aotr"
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "Version"; ValueData: "0.0.1"
; Unlike our own reconstruction, so that the try-out can tell which one is used
Root: HKLM32; Subkey: "SOFTWARE\AotR\Standalone\The Lord of the Rings, The Rise of the Witch-king"; ValueType: dword; ValueName: "Version"; ValueData: "$20009"
Root: HKLM32; Subkey: "SOFTWARE\AotR\Standalone\The Lord of the Rings, The Rise of the Witch-king"; ValueType: string; ValueName: "InstallPath"; ValueData: "{app}\rotwk\"

[Code]
{ The real installer is busy for a long time. This gives the try-out a moment to look and to interrupt. }
procedure Wait;
begin
  if ExtractFileName(CurrentFileName) = 'art.big' then Sleep(12000);
end;
