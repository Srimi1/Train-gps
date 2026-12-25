## Summary

Describe the motivation and key changes in this pull request.

## Screenshots / Screen Recording (if UI changed)

Attach MySkap Paper and Midnight Navy screenshots for UI updates.

## Verification Checklist

- [ ] `./gradlew --no-daemon :app:testDebugUnitTest` passes
- [ ] `./gradlew --no-daemon :app:lintDebug` passes with 0 errors
- [ ] Zero new Kotlin compiler warnings
- [ ] Core offline tracking remains 100% functional without internet
- [ ] No `READ_PHONE_STATE` permission and no secrets/keys committed
