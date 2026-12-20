package at.released.weh.sample.endive.maven;

import at.released.weh.bindings.endive.EndiveEmscriptenHostInstaller;
import at.released.weh.host.EmbedderHost;
import at.released.weh.host.EmbedderHostBuilder;
import run.endive.runtime.ImportFunction;
import run.endive.runtime.ImportValues;
import run.endive.runtime.Instance;
import run.endive.wasm.Parser;
import run.endive.wasm.WasmModule;
import java.util.ArrayList;

public class App {
    public static void main(String[] args) throws Exception {
        // Prepare Host
        var hostBuilder = new EmbedderHostBuilder();
        hostBuilder.fileSystem().setUnrestricted(true);
        try (var embedderHost = hostBuilder.build()) {
            executeWasmCode(embedderHost);
        }
    }

    private static void executeWasmCode(EmbedderHost embedderHost) throws Exception {
        // Prepare WASI and Emscripten host imports
        var installer = new EndiveEmscriptenHostInstaller.Builder()
                .setHost(embedderHost)
                .build();

        ArrayList<ImportFunction> hostFunctions = new ArrayList<>(installer.setupWasiPreview1HostFunctions());
        var emscriptenFinalizer = installer.setupEmscriptenFunctions();
        hostFunctions.addAll(emscriptenFinalizer.getEmscriptenFunctions());

        var hostImports = ImportValues.builder().withFunctions(hostFunctions).build();

        // Load WebAssembly binary
        final WasmModule wasmModule;
        try (var str = Thread.currentThread().getContextClassLoader().getResourceAsStream("helloworld.wasm")) {
            wasmModule = Parser.parse(str);
        }

        // Instantiate the WebAssembly module
        var instance = Instance.builder(wasmModule)
                .withImportValues(hostImports)
                .withInitialize(true)
                .withStart(false)
                .build();

        // Finalize initialization after module instantiation
        var emscriptenRuntime = emscriptenFinalizer.finalize(instance);

        // Initialize Emscripten runtime environment
        emscriptenRuntime.initMainThread();

        // Execute code
        long exitCode = instance.export("main").apply(
                /* argc */ 0,
                /* argv */ 0
        )[0];
    }
}
