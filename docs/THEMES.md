# Theme publishing · نشر الثيمات

The immutable baseline is 12 palettes plus 488 WebP assets in 30 categories. StudioCollection adds ten built-in compositions with stable plate_0 through plate_9 IDs. Keep their order. New style properties have defaults for old archives. Older apps may reject newer custom exports. Preserve original backups.

For remote extensions publish original licensed 800×400 WebP under themes/v1/NN-NN.webp on the integration branch. Append to app/src/preview/assets/natiq-gallery.tsv without changing any prior byte or ordering. Fields separated by pipes are ID, existing category EN and AR, name EN and AR, effect 0–5, byte size, SHA-256, four RGB hex colors (surface, key, function, accent), ISO date and GPL-3.0-only. Use a unique ID and digest, 1–36 letter/digit/space/hyphen/period names and at most 2 MiB per asset. Review license, contrast and decoded dimensions before publishing. Existing apps can explicitly refresh the index and download on demand without installing an update.

The 384 KiB manifest budget and two-part numeric IDs still bound a single feed. There is no fixed row count in the client. The approved origin, HTTPS, disabled redirects and append-only prefix anchor the index. There is no detached signature. A compromised publishing account can add malicious rows. Full image digests are checked before decoding. Only baseline previews ship in the APK. New remote previews need a download. Future packaged catalog updates must preserve the frozen baseline tests and supply matching thumbnails. No executable extensions.

يستطيع الناشر إضافة صفوف إلى نهاية الفهرس مع حفظ المعرفات والبصمات والترخيص. حدّث الفهرس يدويًا لاستقبالها. لا تتضمن الحزمة صورًا مصغّرة لصفوف تُنشر لاحقًا.
