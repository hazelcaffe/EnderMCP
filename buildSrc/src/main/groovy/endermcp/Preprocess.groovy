package endermcp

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
 * 3. The tables versions/renames-*.txt replace whole words, method calls and patterns. In files of step 1 only whole words.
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
        def rules = readRules(mc)
        files.each { path, file ->
            if (excluded.get().any { path.startsWith(it) }) return
            def target = new File(out, path)
            if (!(path ==~ /.*\.(java|json|toml|mcmeta|properties)/)) {
                target.parentFile.mkdirs()
                target.bytes = file.bytes
                return
            }
            // Files made for a version already use its methods, so only whole words are replaced there.
            def fitting = !path.endsWith('.java') ? [] : replaced.containsKey(path) ? rules.findAll { it.plain } : rules
            def text = rename(choose(file, mc), fitting)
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

    /** One line of the tables. If it moves the receiver, the object in front of ".method(" becomes the first argument. */
    private static class Rule {
        Pattern pattern
        String to
        boolean movesReceiver
        boolean plain
    }

    /** The tables: a line "[MC >= 1.21.11]" starts a section. Later lines see the result of earlier ones. */
    private List<Rule> readRules(String mc) {
        List<Rule> all = []
        renames.files.sort { File f -> f.name }.each { File file ->
            boolean active = false
            file.eachLine('UTF-8') { String raw, int n ->
                def line = raw.trim()
                if (!line || line.startsWith('#')) return
                if (line.startsWith('[')) { active = McVersion.matches(mc, line[1..-2]); return }
                // A pattern can hold an arrow itself.
                int cut = line.startsWith('/') ? line.lastIndexOf('/ ->') + 1 : 0
                def pair = line.substring(cut).split(/\s*->\s*/, 2)
                pair[0] = line.substring(0, cut) + pair[0]
                if (pair.length != 2) throw new GradleException("$file:$n: write 'Old -> New'")
                if (!active) return
                // @Name is short for a class in our own version package.
                pair[1] = pair[1].replaceAll(/@(?=[A-Z])/, 'io.github.hazelcaffe.endermcp.version.')
                def from = pair[0]
                if (from.startsWith('/') && from.endsWith('/')) all << new Rule(pattern: Pattern.compile(from[1..-2]), to: pair[1])
                else if (from.startsWith('.') && from.endsWith('(')) all << new Rule(pattern: Pattern.compile('\\s*' + Pattern.quote(from) + '\\s*'), to: pair[1], movesReceiver: true)
                else all << new Rule(pattern: Pattern.compile('(?<![\\w$])' + Pattern.quote(from) + '(?![\\w$])'), to: Matcher.quoteReplacement(pair[1]), plain: true)
            }
        }
        return all
    }

    private static String rename(String text, List<Rule> rules) {
        for (rule in rules) text = rule.movesReceiver ? moveReceiver(text, rule) : rule.pattern.matcher(text).replaceAll(rule.to)
        return text
    }

    /** a.b(c).old(d) becomes New.old(a.b(c), d) */
    private static String moveReceiver(String text, Rule rule) {
        def m = rule.pattern.matcher(text)
        int from = 0
        while (m.find(from)) {
            int start = receiverStart(text, m.start())
            if (start == m.start()) { from = m.end(); continue }
            def receiver = text.substring(start, m.start())
            boolean noArguments = m.end() < text.length() && text.charAt(m.end()) == (char) ')'
            def call = rule.to + receiver + (noArguments ? '' : ', ')
            text = text.substring(0, start) + call + text.substring(m.end())
            // The receiver can hold the same call again.
            from = start + rule.to.length()
            m = rule.pattern.matcher(text)
        }
        return text
    }

    private static int receiverStart(String text, int end) {
        int i = end
        while (i > 0) {
            char c = text.charAt(i - 1)
            if (c == (char) ')' || c == (char) ']') {
                int depth = 0
                while (i > 0) {
                    char d = text.charAt(--i)
                    if (d == (char) ')' || d == (char) ']') depth++
                    else if (d == (char) '(' || d == (char) '[') { if (--depth == 0) break }
                }
                // What is called or indexed. Nothing for a cast or plain parentheses.
                while (i > 0 && Character.isJavaIdentifierPart(text.charAt(i - 1))) i--
            } else if (Character.isJavaIdentifierPart(c)) while (i > 0 && Character.isJavaIdentifierPart(text.charAt(i - 1))) i--
            else break
            int before = i
            while (before > 0 && Character.isWhitespace(text.charAt(before - 1))) before--
            if (before > 0 && text.charAt(before - 1) == (char) '.') {
                i = before - 1
                while (i > 0 && Character.isWhitespace(text.charAt(i - 1))) i--
                continue
            }
            if (before >= 3 && text.substring(before - 3, before) == 'new' && (before == 3 || !Character.isJavaIdentifierPart(text.charAt(before - 4)))) i = before - 3
            break
        }
        return i
    }
}
