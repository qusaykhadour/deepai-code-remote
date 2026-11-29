' Starts the DeepAI Code remote bridge without a console window.
' Used by the Startup shortcut installed by install-autostart.bat.
Option Explicit

Dim fso, shell, baseDir, logDir, command
Set fso = CreateObject("Scripting.FileSystemObject")
Set shell = CreateObject("WScript.Shell")

baseDir = fso.GetParentFolderName(WScript.ScriptFullName)
logDir = fso.BuildPath(baseDir, "logs")
If Not fso.FolderExists(logDir) Then fso.CreateFolder(logDir)

shell.CurrentDirectory = baseDir
command = "cmd.exe /d /c node server.js >> logs\bridge.log 2>&1"
shell.Run command, 0, False
