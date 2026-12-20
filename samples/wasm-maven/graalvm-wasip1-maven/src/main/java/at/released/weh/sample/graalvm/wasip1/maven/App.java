package at.released.weh.sample.graalvm.wasip1.maven;

import at.released.weh.bindings.graalvm255.wasip1.GraalvmWasiPreview1Builder;
import at.released.weh.host.EmbedderHost;
import at.released.weh.host.EmbedderHostBuilder;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;

public class App {
    private static final String HELLO_WORLD_MODULE_NAME = "helloworld";

    public static void main(String[] args) throws Exception {
        new App().start();
    }

    public void start() throws Exception {
        // Prepare source
        var source = Source.newBuilder("wasm", App.class.getResource("helloworld_wasi.wasm"))
                .name(HELLO_WORLD_MODULE_NAME)
                .build();

        // Prepare Host
        var hostBuilder = new EmbedderHostBuilder();
        hostBuilder.fileSystem().addPreopenedDirectory(".", "/data");
        try (var embedderHost = hostBuilder.build()) {
            executeWasmCode(embedderHost, source);
        }
    }

    private void executeWasmCode(EmbedderHost embedderHost, Source wasmSource) {
        // Setup Polyglot Context
        try (var context = Context.newBuilder("wasm").build()) {
            // Compile the source, then create an instance with the WASI imports.
            var module = context.eval(wasmSource);
            var wasi = new GraalvmWasiPreview1Builder().setHost(embedderHost);
            var instance = wasi.instantiate(context, module);

            // Start the command through its exported entry point.
            instance.getMember("exports").invokeMember("_start");
        } catch (PolyglotException exit) {
            // A WASI command can finish by calling proc_exit instead of returning.
            if (!exit.isExit() || exit.getExitStatus() != 0) {
                throw exit;
            }
        }
    }
}
