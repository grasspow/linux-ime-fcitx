package linuxime.tools;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.adapter.MappingSourceNsSwitch;
import net.fabricmc.mappingio.format.MappingFormat;
import net.fabricmc.mappingio.format.proguard.ProGuardFileReader;
import net.fabricmc.mappingio.tree.MemoryMappingTree;
import net.fabricmc.tinyremapper.IMappingProvider;
import net.fabricmc.tinyremapper.OutputConsumerPath;
import net.fabricmc.tinyremapper.TinyRemapper;
import net.fabricmc.tinyremapper.TinyUtils;
import net.fabricmc.tinyremapper.extension.mixin.MixinExtension;

/** Compile against Mojang names; remap only the mod and its Mixin selectors for distribution. */
public final class Remap {
    public static void main(String[] args) throws Exception {
        String ns = args[0];
        Path input = Path.of(args[1]), output = Path.of(args[2]);
        MemoryMappingTree mappings = new MemoryMappingTree();
        try (var reader = Files.newBufferedReader(Path.of(args[3]))) {
            ProGuardFileReader.read(reader, "named", "official", new MappingSourceNsSwitch(mappings, "official"));
        }
        boolean game = ns.equals("named");
        TinyRemapper.Builder builder = TinyRemapper.newRemapper().threads(4).skipLocalVariableMapping(true);
        if (game) {
            builder.withMappings(TinyUtils.createMappingProvider(mappings, "official", "named"));
        } else {
            boolean srg = ns.equals("srg");
            try (var zip = new ZipFile(args[4]); var reader = new BufferedReader(new InputStreamReader(
                    zip.getInputStream(zip.getEntry(srg ? "config/joined.tsrg" : "mappings/mappings.tiny")), StandardCharsets.UTF_8))) {
                if (srg) {
                    // MCPConfig's class names are placeholders. Forge uses Mojang class names
                    // with SRG member names, and TSRG fields have no descriptor.
                    MemoryMappingTree mcp = new MemoryMappingTree();
                    MappingReader.read(reader, MappingFormat.TSRG_2_FILE, mcp);
                    builder.withMappings(srgMembers(mappings, mcp));
                } else {
                    MappingReader.read(reader, MappingFormat.TINY_2_FILE, mappings);
                    builder.withMappings(TinyUtils.createMappingProvider(mappings, "named", "intermediary"));
                }
            }
            builder.extension(new MixinExtension());
        }
        TinyRemapper remapper = builder.build();
        Files.createDirectories(output.getParent());
        Files.deleteIfExists(output);
        try (OutputConsumerPath out = new OutputConsumerPath.Builder(output).build()) {
            if (!game) {
                remapper.readClassPath(Path.of(args[5]));
                out.addNonClassFiles(input);
            }
            remapper.readInputs(input);
            remapper.apply(out);
        } finally {
            remapper.finish();
        }
    }

    private static IMappingProvider srgMembers(MemoryMappingTree moj, MemoryMappingTree mcp) {
        return sink -> {
            for (var cls : moj.getClasses()) {
                var target = mcp.getClass(cls.getSrcName());
                if (target == null) continue;
                String owner = cls.getDstName(0);
                for (var field : cls.getFields()) {
                    var f = target.getField(field.getSrcName(), null);
                    if (f != null) sink.acceptField(new IMappingProvider.Member(owner, field.getDstName(0), field.getDstDesc(0)), f.getDstName(0));
                }
                for (var method : cls.getMethods()) {
                    var m = target.getMethod(method.getSrcName(), method.getSrcDesc());
                    if (m != null) sink.acceptMethod(new IMappingProvider.Member(owner, method.getDstName(0), method.getDstDesc(0)), m.getDstName(0));
                }
            }
        };
    }
}
