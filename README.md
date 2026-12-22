# DocFlow

Android-приложение для документов: открывает PDF, Word (.docx), Excel (.xlsx) и PowerPoint (.pptx).

Файлы никуда не отправляются. Интернет нужен только для проверки обновлений в релизах этого репозитория.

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
- Шрифты Onest, Carlito, Tinos и Arimo с Google Fonts
