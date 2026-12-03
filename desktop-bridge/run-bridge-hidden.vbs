' Starts the DeepAI Code remote bridge without a console window.
' Used by the Scheduled Task installed by install-autostart.bat and by start.bat.
' If port 3774 is already owned by another bridge, server.js logs one warning
' and exits, so this launcher never creates a second listener.
Option Explicit

Dim fso, shell, baseDir, logDir, logPath, oldLog, command
Set fso = CreateObject("Scripting.FileSystemObject")
Set shell = CreateObject("WScript.Shell")

baseDir = fso.GetParentFolderName(WScript.ScriptFullName)
logDir = fso.BuildPath(baseDir, "logs")
If Not fso.FolderExists(logDir) Then fso.CreateFolder(logDir)

logPath = fso.BuildPath(logDir, "bridge.log")
If fso.FileExists(logPath) Then
  If fso.GetFile(logPath).Size > 5242880 Then
    oldLog = logPath & ".1"
    On Error Resume Next
    If fso.FileExists(oldLog) Then fso.DeleteFile oldLog, True
    fso.MoveFile logPath, oldLog
    On Error GoTo 0
  End If
End If

shell.CurrentDirectory = baseDir
command = "cmd.exe /d /c node server.js --no-qr >> logs\bridge.log 2>&1"
shell.Run command, 0, False