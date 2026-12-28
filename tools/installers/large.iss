; A large installer with the same settings as the mod's might have, for measuring how long it takes.
; Built by tools/try_installers.py.
;
; iscc /DFiles=<folder> large.iss

[Setup]
AppId=Age of the Ring Standalone
AppName=Age of the Ring Standalone
AppVersion=0.0.3
DefaultDirName={sd}\AgeoftheRing
OutputBaseFilename=AotR_Standalone_0.0.3_Installer
Compression=lzma2/max
SolidCompression=yes
DiskSpanning=yes
SlicesPerDisk=2
DiskSliceSize=100000000

[Files]
Source: "{#Files}\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion

[Registry]
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "StandalonePath"; ValueData: "{app}"
Root: HKLM32; Subkey: "SOFTWARE\AotR"; ValueType: string; ValueName: "InstallPath"; ValueData: "{app}\aotr"
