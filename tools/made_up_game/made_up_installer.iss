; A stand-in for the mod team's installer, for tools/try_launcher.py. It is made with the same tool,
; its parts have the same kind of names, and it puts made-up files where the real one puts the game.
; The folder with the files has to be there first: see the installer job in .github/workflows/build.yml.
;
; iscc made_up_installer.iss
; iscc /Oslow_installer /DFiles=slow_files /DMethod=bzip/9 /DPart=60000000 made_up_installer.iss
; iscc /Onew_installer /DFiles=new_files /DVersion=0.0.2 made_up_installer.iss

#ifndef Files
#define Files "files"
#endif
#ifndef Method
#define Method "none"
#endif
#ifndef Part
#define Part "4000000"
#endif
#ifndef Version
#define Version "0.0.1"
#endif

[Setup]
AppId=Age of the Ring Standalone
AppName=Age of the Ring Standalone
AppVersion={#Version}
DefaultDirName={sd}\AgeoftheRing
OutputDir=installer
OutputBaseFilename=AotR_Standalone_{#Version}_Installer
Compression={#Method}
DiskSpanning=yes
SlicesPerDisk=2
DiskSliceSize={#Part}

[Files]
Source: "{#Files}\*"; Excludes: "\settings"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion; BeforeInstall: Wait
Source: "{#Files}\settings\*"; DestDir: "{code:getAOTRRoamingDir}"; Flags: recursesubdirs ignoreversion

[Icons]
Name: "{autodesktop}\Age of the Ring Launcher"; Filename: "{app}\AotR_Launcher.exe"

[Registry]
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "StandalonePath"; ValueData: "{app}"
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "InstallPath"; ValueData: "{app}\aotr"
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "Version"; ValueData: "{#Version}"
; Unlike our own reconstruction, so that the try-out can tell which one is used
Root: HKLM32; Subkey: "SOFTWARE\AotR\Standalone\The Lord of the Rings, The Rise of the Witch-king"; ValueType: dword; ValueName: "Version"; ValueData: "$20009"
Root: HKLM32; Subkey: "SOFTWARE\AotR\Standalone\The Lord of the Rings, The Rise of the Witch-king"; ValueType: string; ValueName: "InstallPath"; ValueData: "{app}\rotwk\"

[Code]
{ The real installer has a function with this name for the folder with the game's settings }
function getAOTRRoamingDir(Param: String): String;
begin
  Result := ExpandConstant('{userappdata}\Age of the Ring');
end;

{ The real installer is busy for a long time. This gives the try-out a moment to look and to interrupt. }
procedure Wait;
begin
  if ExtractFileName(CurrentFileName) = 'art.big' then Sleep(12000);
end;
