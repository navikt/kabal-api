# kabal-api
API for klage- og ankebehandling i klageinstansen.

# Linting and verification

This project uses ktlint and detekt for linting and static code analysis.

```
./gradlew ktlintFormat   # auto-fix formatting
./gradlew ktlintCheck    # verify formatting
./gradlew detektMain detektTest
```

detekt is scoped to the `NamedArguments` rule, which requires call sites with more
than one argument to name their arguments.
