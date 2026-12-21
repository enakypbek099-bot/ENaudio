# ENplayer — CONTINUATION (после этапов A+B+C)

Проект: Kotlin + Compose + Media3 ExoPlayer, пакет com.enplayer. Эталон — ENplayer.html. WebView нет.
СБОРКА: НЕ ПРОВЕРЕНА (в среде нет Android SDK/Google Maven). Собрать через GitHub Actions (.github/workflows/build.yml).

Сделано в коде (всё NOT TESTED на устройстве):
- data/LibraryImport.kt: импорт пачками по 4 файла, треки появляются в списке сразу; реальный прогресс
  (LibraryViewModel.scan -> ScanOverlay); takePersistableUriPermission; отчёт об ошибках показывается только при
  ошибках или если ничего не добавлено; lastPlayedAt/playCount, лайк, удаление из списка (файл на устройстве не трогается).
- player/PlayerViewModel.kt: ExoPlayer, логика HTML playTrack/togglePlay/playNext/playPrev/shuffle/repeat.
- ui/player/MiniPlayer.kt, ui/player/NowPlayingScreen.kt (только стиль «Классика»).
- ui/components/CoverImage.kt: обложки из embedded art (файл в cacheDir/covers), иначе DEFAULT_COVER из HTML
  (res/drawable-nodpi/default_cover.jpg — байты извлечены из HTML).
- ui/components/ScanOverlay.kt: оверлей сканирования и тост (HTML #scanOverlay, .toast).
- MainActivity.kt: подключение, анимация «Сканировать» из меню (как в HTML, 1550 мс).

Не сделано: Service/MediaSession; 3 других стиля плеера; текст песни; меню «•••» трека; значок качества;
плейлисты; экраны Поиск / Настройки / Эквалайзер (вкладки пока пустые); DSP.
Ближайший шаг: собрать APK, проверить на S24: импорт -> тап по треку -> звук -> мини-плеер -> NowPlaying.
Затем этап E: Поиск (HTML 5485-5504) -> Настройки -> Эквалайзер.
