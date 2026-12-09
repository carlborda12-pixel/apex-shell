; Al desinstalar Apex Deck, Windows vuelve a usar el Explorador como interfaz.
!macro NSIS_HOOK_PREUNINSTALL
  DeleteRegValue HKCU "Software\Microsoft\Windows NT\CurrentVersion\Winlogon" "Shell"
!macroend
