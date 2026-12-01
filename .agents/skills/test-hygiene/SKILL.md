# Test hygiene skill

## Goals
Fast, deterministic, non-duplicated JUnit 5 tests that pin real behavior. Use the offline (`-o`)
command table in [AGENTS.md](../../../AGENTS.md); JDK 25 lives at
`/usr/lib/jvm/zulu25-ca-amd64`.

## Rules
- One shared fixture/helper per concept; extend the existing helper instead of copying setup code.
- No sleeps, no real network, no real database server, no server startup. SQLite/H2 in-memory and
  Mockito are fine.
- Each test asserts one behavior and has a name that states it
  (`shouldRejectExpiredCode`, not `testVerify2`).
- Delete a test only when another test asserts the same behavior; note the replacement in the report.
- Parameterize repeated cases with `@ParameterizedTest` instead of copy-paste.
- Keep new tests next to the class they cover, same package.
- Test runtime target: the whole changed class suite under 10 seconds.
