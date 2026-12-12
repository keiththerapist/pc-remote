' Запуск сервера PC Remote без окна.
' Используется ярлыком в папке "Автозагрузка".
Set fso = CreateObject("Scripting.FileSystemObject")
Set shell = CreateObject("WScript.Shell")
folder = fso.GetParentFolderName(WScript.ScriptFullName)
shell.CurrentDirectory = folder
WScript.Sleep 10000
shell.Run """" & folder & "\autostart.bat""", 0, False
