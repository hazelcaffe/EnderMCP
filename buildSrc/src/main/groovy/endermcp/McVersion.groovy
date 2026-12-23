package endermcp

/** Compares Minecraft versions: 1.20.6 < 1.21 < 1.21.11 < 26.1. */
class McVersion {
    static int compare(String a, String b) {
        def x = a.split(/\./)*.toInteger(), y = b.split(/\./)*.toInteger()
        for (int i = 0; i < Math.max(x.size(), y.size()); i++) {
            int c = (i < x.size() ? x[i] : 0) <=> (i < y.size() ? y[i] : 0)
            if (c != 0) return c
        }
        return 0
    }

    /** Conditions such as ">= 1.21.2", or several joined with &&, or alternatives joined with ||. "MC" in front is optional. */
    static boolean matches(String mc, String condition) {
        condition.split(/\|\|/).any { any ->
            any.split(/&&/).every { one ->
                def m = one.trim() =~ /^(?:MC\s*)?(>=|<=|>|<|==|!=)\s*(\d+(?:\.\d+)*)$/
                if (!m) throw new IllegalArgumentException("Not a version condition: '${one.trim()}'. Write it like MC >= 1.21.2")
                int c = compare(mc, m[0][2] as String)
                switch (m[0][1]) {
                    case '>=': return c >= 0
                    case '<=': return c <= 0
                    case '>': return c > 0
                    case '<': return c < 0
                    case '==': return c == 0
                    default: return c != 0
                }
            }
        }
    }

    /** Folder names for overrides: from-1.21.2, upto-1.20.6, 1.21.2-1.21.4 or a single version. Both ends are included. */
    static boolean inRange(String mc, String range) {
        if (range.startsWith('from-')) return compare(mc, range - 'from-') >= 0
        if (range.startsWith('upto-')) return compare(mc, range - 'upto-') <= 0
        def ends = range.split('-')
        return compare(mc, ends[0]) >= 0 && compare(mc, ends[-1]) <= 0
    }
}
