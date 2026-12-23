# DocFlow

Android-приложение для документов: открывает PDF, Word (.docx), Excel (.xlsx) и PowerPoint (.pptx), правит текст в Word и ячейки в Excel с пересчётом формул, сканирует бумаги камерой в PDF, распознаёт текст на казахском, русском и английском, переносит таблицы со снимка в Excel и ставит подпись в PDF.

Файлы остаются на телефоне. Интернет нужен для обновлений из релизов этого репозитория, для загрузки языков при первом распознавании и для сканера Google ML Kit: снимки он обрабатывает на телефоне, но при первом запуске скачивается и передаёт Google статистику работы.

## Сборка

Нужны JDK 17 и Android SDK 36 (путь к SDK в `local.properties`).

```
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

## Чужой код

- [docx-preview](https://github.com/VolodymyrBaydalka/docxjs), Apache-2.0
- [PptxViewJS](https://www.npmjs.com/package/pptxviewjs), MIT
- [JSZip](https://github.com/Stuk/jszip), MIT
- [Chart.js](https://github.com/chartjs/Chart.js), MIT
- [fast-formula-parser](https://github.com/LesterLyu/fast-formula-parser), MIT
- [ML Kit Document Scanner](https://developers.google.com/ml-kit/vision/doc-scanner), условия Google
- [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android), Apache-2.0
- [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android) и языки [tessdata_fast](https://github.com/tesseract-ocr/tessdata_fast), Apache-2.0
- Шрифты Onest, Carlito, Tinos и Arimo с Google Fonts
