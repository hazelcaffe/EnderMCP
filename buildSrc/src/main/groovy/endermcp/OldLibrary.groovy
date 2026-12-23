package endermcp

import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode

import java.nio.file.FileSystem
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path

/** Java's own library as it was in an older version. Every JDK carries that list in lib/ct.sym, for javac --release. */
class OldLibrary implements Closeable {
    private final FileSystem symbols = FileSystems.newFileSystem(Path.of(System.getProperty('java.home'), 'lib', 'ct.sym'))
    private final Map<String, Object> classes = [:]
    private final List<Path> folders = []

    OldLibrary(int version) {
        // A folder is named after all versions it holds for, one character each: 8, 9, A for 10, B for 11...
        def code = Character.toUpperCase(Character.forDigit(version, 36)).toString()
        Files.list(symbols.getPath('/')).withCloseable { all ->
            all.toList().findAll { (it.fileName.toString() - '/').contains(code) && !it.fileName.toString().contains('-') }.each { dir ->
                if (version < 9) folders << dir
                else Files.list(dir).withCloseable { modules -> folders.addAll(modules.toList()) }
            }
        }
    }

    private ClassNode find(String name) {
        def known = classes.computeIfAbsent(name) {
            // Before Java 9 the classes are not in module folders, but newer JDKs may sort them that way too.
            def file = folders.collect { it.resolve(name + '.sig') }.find { Files.exists(it) }
                    ?: folders.collectMany { f -> Files.isDirectory(f) ? Files.list(f).withCloseable { it.toList() } : [] }.collect { it.resolve(name + '.sig') }.find { Files.exists(it) }
            if (!file) return false
            def node = new ClassNode()
            new ClassReader(Files.readAllBytes(file)).accept(node, 0)
            return node
        }
        return known ?: null
    }

    boolean has(String owner, String method, String descriptor) {
        def type = find(owner)
        if (type == null) return false
        // Signature polymorphic methods are listed with other parameters.
        if (owner == 'java/lang/invoke/MethodHandle' || owner == 'java/lang/invoke/VarHandle') return true
        if (type.methods.any { it.name == method && it.desc == descriptor }) return true
        if (type.superName && has(type.superName, method, descriptor)) return true
        if (type.interfaces.any { has(it, method, descriptor) }) return true
        return (type.access & 0x200) != 0 && owner != 'java/lang/Object' && has('java/lang/Object', method, descriptor)
    }

    @Override void close() { symbols.close() }
}
