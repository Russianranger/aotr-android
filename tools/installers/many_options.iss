; An installer that uses many of Inno Setup's options, for tools/try_installers.py. It gets built with
; many versions of Inno Setup, to check that the app unpacks the same files as the installer itself.
;
; iscc /DFiles=<folder> /DMethod=lzma2/max /DSolid=yes /DSpanning=yes /DThreads=1 many_options.iss

[Setup]
AppId=Made-up installer
AppName=Made-up installer
AppVersion=0.0.1
DefaultDirName={sd}\MadeUp
OutputBaseFilename=AotR_Made_up_Installer
Compression={#Method}
SolidCompression={#Solid}
LZMANumBlockThreads={#Threads}
LZMABlockSize=2048
DiskSpanning={#Spanning}
SlicesPerDisk=2
DiskSliceSize=3000000
PrivilegesRequired=admin

[Languages]
Name: "german"; MessagesFile: "compiler:Languages\German.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[Types]
Name: "full"; Description: "Everything"
Name: "small"; Description: "Small"

[Components]
Name: "main"; Description: "Main"; Types: full small; Flags: fixed
Name: "music"; Description: "Music"; Types: full
Name: "extras"; Description: "Extras"; Types: small

[Tasks]
Name: "icon"; Description: "Icon"
Name: "rare"; Description: "Rare"; Flags: unchecked

[Dirs]
Name: "{app}\aotr\Maps"
Name: "{userappdata}\MadeUp"

[Files]
Source: "{#Files}\*"; DestDir: "{app}"; Flags: recursesubdirs createallsubdirs ignoreversion
; What happens to these depends on the choices above
Source: "{#Files}\one.txt"; DestDir: "{app}\chosen"; Components: music and not extras
Source: "{#Files}\one.txt"; DestDir: "{app}\left out"; Components: extras
Source: "{#Files}\one.txt"; DestDir: "{app}\left out"; Tasks: rare
Source: "{#Files}\one.txt"; DestDir: "{app}\left out"; Languages: german
Source: "{#Files}\one.txt"; DestDir: "{app}\left out"; Flags: onlyifdestfileexists
Source: "{#Files}\one.txt"; DestDir: "{app}\checked"; Check: IsSomething
; The later file replaces the earlier one, but not in the second line
Source: "{#Files}\one.txt"; DestDir: "{app}\ini"; DestName: "UNIT_00001.ini"; Tasks: icon
Source: "{#Files}\one.txt"; DestDir: "{app}\ini"; DestName: "unit_00002.ini"; Flags: onlyifdoesntexist
Source: "{#Files}\one.txt"; DestDir: "{app}"; DestName: "with {{braces}.txt"
; For other places
Source: "{#Files}\one.txt"; DestDir: "{userappdata}\MadeUp"
Source: "{#Files}\one.txt"; DestDir: "{tmp}"; Flags: deleteafterinstall
Source: "{#Files}\one.txt"; Flags: dontcopy

[Icons]
Name: "{userappdata}\MadeUp\Shortcut"; Filename: "{app}\one.txt"

[INI]
Filename: "{app}\made.ini"; Section: "One"; Key: "Two"; String: "Three"

[Registry]
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "StandalonePath"; ValueData: "{app}"
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "InstallPath"; ValueData: "{app}\aotr"
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "AppDataPath"; ValueData: "{userappdata}\MadeUp"
Root: HKLM32; Subkey: "SOFTWARE\AotR\Standalone\Game"; ValueType: binary; ValueName: "Bytes"; ValueData: "00 ff 7a"
Root: HKLM32; Subkey: "SOFTWARE\AotR\Standalone\Game"; ValueType: dword; ValueName: "Number"; ValueData: "$8001"
Root: HKLM32; Subkey: "SOFTWARE\AotR\Standalone\Game"; ValueType: string; ValueName: ""; ValueData: "a {{brace} and ""quotes"""
Root: HKLM32; Subkey: "SOFTWARE\MadeUp"; ValueType: string; ValueName: "Other"; ValueData: "x"

[InstallDelete]
Type: files; Name: "{app}\old.txt"

[UninstallDelete]
Type: files; Name: "{app}\new.txt"

[Run]
Filename: "{app}\missing.exe"; Parameters: "/quiet"; Flags: skipifdoesntexist

[UninstallRun]
Filename: "{app}\missing.exe"; Parameters: "/remove"; RunOnceId: "x"; Flags: skipifdoesntexist

[Code]
function IsSomething: Boolean;
begin
  Result := True;
end;
