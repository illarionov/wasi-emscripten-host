# Module test-wasi-testsuite:bindings-test

Module for running integration tests from [wasi-testsuite] using our bindings.

On the JVM, the Chasm interpreter and Chasm AOT run the same WASI Preview 1 cases.
The AOT runner compiles each guest to JVM classes in memory and supplies the imports
requested by the compiled module.

To run the Chasm AOT cases separately, use the test package filter.

```sh
./gradlew :test-wasi-testsuite:bindings-test:jvmTest --tests '*chasmaot*'
```

[wasi-testsuite]: https://github.com/WebAssembly/wasi-testsuite/
