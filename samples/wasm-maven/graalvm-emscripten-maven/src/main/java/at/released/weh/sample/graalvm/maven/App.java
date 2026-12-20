package at.released.weh.sample.graalvm.maven;

import at.released.weh.bindings.graalvm255.GraalvmHostFunctionInstaller;
import at.released.weh.host.EmbedderHost;
import at.released.weh.host.EmbedderHostBuilder;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;

public class App {
    private static final String HELLO_WORLD_MODULE_NAME = "helloworld";

    public static void main(String[] args) throws Exception {
        new App().start();
    }

    public void start() throws Exception {
        // Prepare source
        var source = Source.newBuilder("wasm", App.class.getResource("helloworld.wasm"))
                .name(HELLO_WORLD_MODULE_NAME)
                .build();

        // Prepare Host
        var hostBuilder = new EmbedderHostBuilder();
        hostBuilder.fileSystem().setUnrestricted(true);
        try (var embedderHost = hostBuilder.build()) {
            executeWasmCode(embedderHost, source);
        }
    }

    private void executeWasmCode(EmbedderHost embedderHost, Source wasmSource) {
        // Setup Polyglot Context
        try (var context = Context.newBuilder("wasm").build()) {
            // Set up the host functions for env and WASI.
            var installer = new GraalvmHostFunctionInstaller.Builder(context).setHost(embedderHost).build();

            // Compile the module and link its imports to the host functions.
            var module = context.eval(wasmSource);
            try (var environment = installer.instantiate(module)) {
                // Initialize the Emscripten runtime and run the guest's constructors before main.
                environment.getEmscriptenRuntime().initMainThread();

                // This example passes no command-line arguments, so argv is a null pointer.
                var main = environment.getInstance().getMember("exports").getMember("main");
                main.execute(/* argc */ 0, /* argv */ 0).asInt();
            }
        }
    }
}
