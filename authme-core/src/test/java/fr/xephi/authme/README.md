# Test helpers in `fr.xephi.authme`

Shared, dependency-free utilities used by the core tests. Keep them small and reuse them instead of
adding another local copy.

| Need | Helper |
| --- | --- |
| Load a fixture from main/test resources | `TestHelper.getJarFile(path)` / `getJarPath(path)`; paths may be absolute (leading `/`) or relative to this package |
| Find a file at the repository root (works from any working directory) | `TestHelper.findProjectRoot()` |
| Configure the global console logger | `TestHelper.setupLogger()` (mock) or `setRealLogger()`; both mutate global state, so reset it in tests that depend on a previous logger |
| Set up a player IP or a Settings mock | `TestHelper.mockIpAddressToPlayer(...)`, `returnDefaultsForAllProperties(...)` |
| Read/write a field, invoke a private method, run `@PostConstruct` | `ReflectionTestUtils` — use only when absolutely necessary; it searches superclasses and unwraps invocation errors |
| Match `HashedPassword`, `PlayerAuth` fields or string length | `AuthMeMatchers` (`equalToHash`, `hasAuthBasicData`, `hasRegistrationInfo`, `hasAuthLocation`, `stringWithLength`) |
| Compare all fields of two objects | `IsEqualByReflectionMatcher.hasEqualValuesOnAllFields(expected)` (intended for Mockito `argThat`) |
| Find classes under `src/main/java` or `src/test/java` | `ClassCollector` — the filesystem walk and class loading are cached per root for the whole JVM; call `ClassCollector.clearCache()` only if the source tree changes at runtime |

Consistency tests (`ClassesConsistencyTest`, `PluginYmlConsistencyTest`, `RebrandCompatibilityTest`,
`CodeClimateConfigTest`) resolve repository files through `TestHelper.findProjectRoot()` so they pass
whether Maven starts them in `authme-core` or in the repository root.
