# Güvenlik kuralı testleri

`database.rules.json` dosyasını bilgisayardaki Firebase Emulator Suite ile dener. Canlı projeye bağlanmaz (`demo-watchlist`),
uygulamaya ve CI'ya girmez.

Gerekenler: Node 20+, `firebase-tools`, Java 21+.

```
cd tools/rules-test
npm install
npm test            # kuralları dener
npm run emulators   # uygulamayı denemek için Auth ve veritabanını açar
```

Uygulamayı yerel Firebase ile denemek için (yalnızca debug): `gradlew installDebug -PfirebaseEmulator=10.0.2.2`
Yerel veritabanı yeniden bağlanırken 127.0.0.1 adresini verir; emülatörde `adb reverse tcp:9000 tcp:9000` da gerekir.
