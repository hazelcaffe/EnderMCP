package endermcp

import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.api.DefaultTask
import org.gradle.process.ExecOperations
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.Remapper

import javax.inject.Inject
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Makes a jar of Java 21 classes run on an older Java. JvmDowngrader rewrites the class files. Where they used newer library
 * methods they then call its own (LGPL) replacements, so those calls are pointed to ours in common/src/jdk instead, and only
 * the ones in use go into the jar.
 */
@CacheableTask
abstract class DowngradeJar extends DefaultTask {
    static final String THEIRS = 'xyz/wagyourtail/jvmdg/', OURS = 'io/github/hazelcaffe/endermcp/jdk/'

    /** Calls that JvmDowngrader doesn't know. */
    static final Map<String, String> EXTRA = ['java/util/concurrent/Executors.newThreadPerTaskExecutor': 'J_U_C_Executors']

    @InputFile @PathSensitive(PathSensitivity.NONE) abstract RegularFileProperty getInput()
    @Input abstract Property<Integer> getJavaVersion()
    @Classpath abstract ConfigurableFileCollection getDowngrader()
    /** The input's compile classpath, for finding out which class inherits which method. */
    @CompileClasspath abstract ConfigurableFileCollection getClasspath()
    @InputFiles @PathSensitive(PathSensitivity.RELATIVE) abstract ConfigurableFileCollection getReplacements()
    @OutputFile abstract RegularFileProperty getOutput()
    @Inject abstract ExecOperations getExec()

    @TaskAction
    void run() {
        def plain = new File(temporaryDir, 'plain.jar')
        plain.delete()
        exec.javaexec {
            it.classpath = downgrader
            it.workingDir = temporaryDir
            it.mainClass = 'xyz.wagyourtail.jvmdg.cli.Main'
            it.args '-c', javaVersion.get() + 44, '-l', 'ERROR', 'downgrade', '-t', input.get().asFile, plain, '-cp', classpath.files.findAll { f -> f.exists() }.join(File.pathSeparator)
        }
        Map<String, byte[]> ours = [:]
        replacements.files.each { dir ->
            if (dir.directory) dir.eachFileRecurse { f -> if (f.name.endsWith('.class')) ours[dir.toPath().relativize(f.toPath()).toString().replace('\\', '/') - '.class'] = f.bytes }
        }
        def missing = new TreeSet<String>(), queue = new ArrayDeque<String>(), added = new TreeSet<String>()
        def need = { String name -> if (ours.containsKey(name) && added.add(name)) queue << name }
        def library = new OldLibrary(javaVersion.get())
        def out = output.get().asFile
        out.parentFile.mkdirs()
        out.withOutputStream { stream ->
            def zip = new ZipOutputStream(stream)
            def write = { String name, byte[] data ->
                def entry = new ZipEntry(name)
                entry.time = 0x1a000000000L // reproducible, like Gradle's own jars
                zip.putNextEntry(entry)
                zip.write(data)
                zip.closeEntry()
            }
            new JarFile(plain).withCloseable { jar ->
                jar.entries().toList().findAll { !it.directory }.each { e ->
                    def data = jar.getInputStream(e).bytes
                    write(e.name, e.name.endsWith('.class') ? redirect(data, ours, need, missing, library) : data)
                }
            }
            while (queue) {
                def name = queue.poll()
                new ClassReader(ours[name]).accept(new ClassRemapper(null, new Remapper(Opcodes.ASM9) {
                    @Override String map(String type) { need(type); type }
                }), 0)
                write(name + '.class', ours[name])
            }
            zip.finish()
            library.close()
        }
        if (missing) throw new GradleException("Java ${javaVersion.get()} doesn't have these, so they need a replacement in common/src/jdk/java (see docs/PORTING.md):\n  " + missing.join('\n  '))
    }

    static byte[] redirect(byte[] data, Map<String, byte[]> ours, Closure need, Set<String> missing, OldLibrary library) {
        def writer = new ClassWriter(0)
        new ClassReader(data).accept(extraCalls(new ClassRemapper(writer, new Remapper(Opcodes.ASM9) {
            @Override String map(String type) {
                if (!type.startsWith(THEIRS)) return type
                def name = OURS + type.substring(type.lastIndexOf('/') + 1)
                if (!ours.containsKey(name)) missing << type
                need(name)
                return name
            }

            @Override String mapMethodName(String owner, String name, String descriptor) {
                if (owner.startsWith(THEIRS)) {
                    def target = ours[map(owner)]
                    if (target != null && !hasMethod(target, name, mapMethodDesc(descriptor))) missing << "$owner.$name$descriptor".toString()
                }
                return name
            }
        }), need, missing, library), 0)
        return writer.toByteArray()
    }

    /** Sends the EXTRA calls to our classes, and checks that every other method of Java's library is there. */
    static ClassVisitor extraCalls(ClassVisitor next, Closure need, Set<String> missing, OldLibrary library) {
        new ClassVisitor(Opcodes.ASM9, next) {
            @Override MethodVisitor visitMethod(int access, String n, String d, String signature, String[] exceptions) {
                new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, n, d, signature, exceptions)) {
                    @Override void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
                        def extra = EXTRA["$owner.$name".toString()]
                        if (extra && opcode == Opcodes.INVOKESTATIC) {
                            need(OURS + extra)
                            super.visitMethodInsn(opcode, OURS + extra, name, descriptor, false)
                            return
                        }
                        if (owner.startsWith('java/') && !library.has(owner, name, descriptor)) missing << "$owner.$name$descriptor".toString()
                        super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
                    }
                }
            }
        }
    }

    static boolean hasMethod(byte[] type, String name, String descriptor) {
        boolean found = false
        new ClassReader(type).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override MethodVisitor visitMethod(int access, String n, String d, String signature, String[] exceptions) {
                found |= n == name && d == descriptor
                return null
            }
        }, ClassReader.SKIP_CODE)
        return found
    }
}
