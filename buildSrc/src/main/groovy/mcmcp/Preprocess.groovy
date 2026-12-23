package mcmcp

import groovy.transform.CompileStatic
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*

import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Turns the sources, which are written for the default Minecraft version, into those for another one.
 * 1. A file in a matching folder versions/src/<range>/<module>/ replaces the one with the same path, or is added.
 * 2. //#if MC >= 1.21.2, //#elseif ..., //#else, //#endif choose lines. Lines for other versions start with //$$.
 *    A file that has no code left is dropped, and so is its entry in the mixin list.
 * 3. The tables versions/renames-*.txt replace whole words.
 * Lines keep their numbers, so compiler errors point to the right place in the original.
 */
@CacheableTask
@CompileStatic
abstract class Preprocess extends DefaultTask {
    @Input abstract Property<String> getMinecraft()
    /** Module names, used for the overrides: common, fabric... */
    @Input abstract ListProperty<String> getModules()
    /** java, test or resources */
    @Input abstract Property<String> getKind()
    @InputFiles @PathSensitive(PathSensitivity.RELATIVE) abstract ConfigurableFileCollection getSources()
    @InputFiles @PathSensitive(PathSensitivity.RELATIVE) abstract ConfigurableFileCollection getOverrides()
    @InputFiles @PathSensitive(PathSensitivity.NONE) abstract ConfigurableFileCollection getRenames()
    /** Sources that are left out, as path prefixes. */
    @Input abstract ListProperty<String> getExcluded()
    @OutputDirectory abstract DirectoryProperty getOutput()

    private static final Pattern DIRECTIVE = Pattern.compile(/^\s*(?:\/\/|#)#(if|elseif|else|endif)\b\s*(.*?)\s*$/)
    private static final Pattern INACTIVE = Pattern.compile(/^(\s*)(?:\/\/|#)\$\$ ?/)

    /** Override folders for this version, module and kind. Two that hold the same file are an error. */
    static List<File> overrideDirs(File root, String mc, List<String> modules, String kind) {
        def ranges = (root.listFiles() ?: new File[0]).findAll { File f -> f.directory && McVersion.inRange(mc, f.name) }.sort { File f -> f.name }
        return ranges.collectMany { File r -> modules.collect { new File(r, "$it/$kind") } }.findAll { File f -> f.directory }
    }

    @TaskAction
    void run() {
        def mc = minecraft.get()
        def out = output.get().asFile
        out.deleteDir()
        Map<String, File> files = new TreeMap<>()
        sources.files.each { collect(it, files, null) }
        Map<String, File> replaced = [:]
        overrides.files.each { collect(it, files, replaced) }
        def words = readRenames(mc)
        files.each { path, file ->
            if (excluded.get().any { path.startsWith(it) }) return
            def target = new File(out, path)
            if (!(path ==~ /.*\.(java|json|toml|mcmeta|properties)/)) {
                target.parentFile.mkdirs()
                target.bytes = file.bytes
                return
            }
            def text = rename(choose(file, mc), path.endsWith('.java') ? words : [:])
            // Everything was for other versions.
            if (path.endsWith('.java') && !(text =~ /(?m)^(?!import |package )[^\s\/*].*/)) return
            target.parentFile.mkdirs()
            target.setText(text, 'UTF-8')
        }
    }

    private static void collect(File dir, Map<String, File> files, Map<String, File> once) {
        if (!dir.directory) return
        dir.eachFileRecurse { File f ->
            if (!f.file) return
            def path = dir.toPath().relativize(f.toPath()).toString().replace('\\', '/')
            if (once != null && once.put(path, f)) throw new GradleException("Two override folders match and both have $path")
            files[path] = f
        }
    }

    private static String choose(File file, String mc) {
        def text = file.getText('UTF-8')
        if (!text.contains('#if')) return text
        // For each open #if: [is the current branch active, was any branch active, was the surrounding code active]
        List<boolean[]> open = []
        def lines = text.split('\n', -1) as List<String>
        def result = []
        lines.eachWithIndex { String line, int i ->
            try {
                def m = DIRECTIVE.matcher(line)
                if (m.matches()) {
                    boolean outer = open.isEmpty() || open.last()[0]
                    switch (m.group(1)) {
                        case 'if':
                            boolean yes = McVersion.matches(mc, m.group(2))
                            open << ([outer && yes, yes, outer] as boolean[])
                            break
                        case 'elseif':
                            def b = open.last()
                            boolean now = !b[1] && McVersion.matches(mc, m.group(2))
                            b[0] = b[2] && now
                            b[1] = b[1] || now
                            break
                        case 'else':
                            def b = open.last()
                            b[0] = b[2] && !b[1]
                            b[1] = true
                            break
                        default: open.removeLast()
                    }
                    result << ''
                } else if (open.isEmpty()) result << line
                else result << (open.last()[0] ? INACTIVE.matcher(line).replaceFirst('$1') : '')
            } catch (NoSuchElementException | IllegalArgumentException e) {
                throw new GradleException("${file}:${i + 1}: ${e instanceof NoSuchElementException ? 'no #if is open here' : e.message}")
            }
        }
        if (!open.isEmpty()) throw new GradleException("$file: an #if has no #endif")
        return result.join('\n')
    }

    /** The tables: a line "[MC >= 1.21.11]" starts a section, "Old -> New" replaces a word. Later lines see the result of earlier ones. */
    private Map<Pattern, String> readRenames(String mc) {
        Map<Pattern, String> all = new LinkedHashMap<>()
        renames.files.sort { File f -> f.name }.each { File file ->
            boolean active = false
            file.eachLine('UTF-8') { String raw, int n ->
                def line = raw.replaceFirst(/\s*#.*/, '').trim()
                if (!line) return
                if (line.startsWith('[')) { active = McVersion.matches(mc, line[1..-2]); return }
                def pair = line.split(/\s*->\s*/, 2)
                if (pair.length != 2) throw new GradleException("$file:$n: write 'Old -> New'")
                if (active) all[Pattern.compile('(?<![\\w$])' + Pattern.quote(pair[0]) + '(?![\\w$])')] = Matcher.quoteReplacement(pair[1])
            }
        }
        return all
    }

    private static String rename(String text, Map<Pattern, String> words) {
        words.each { pattern, to -> text = pattern.matcher(text).replaceAll(to) }
        return text
    }
}
