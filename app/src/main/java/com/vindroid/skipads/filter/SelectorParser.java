package com.vindroid.skipads.filter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Parser descendente de un subconjunto de CSS/uBO, con traducción de sintaxis web. */
public final class SelectorParser {
    private static final Set<String> HTML_ANY = new HashSet<>(Arrays.asList(
            "div", "span", "section", "article", "li", "ul", "ol", "p", "header", "footer",
            "main", "aside", "nav", "img", "figure", "h1", "h2", "h3", "h4", "body"));
    private static final Set<String> HTML_CLICK = new HashSet<>(Arrays.asList("a", "button"));
    private static final Set<String> WEB_ATTRS = new HashSet<>(Arrays.asList(
            "href", "aria-label", "title", "alt", "role", "data-testid", "src", "style"));
    private static final Set<String> ACTIONS = new HashSet<>(Arrays.asList(
            "click", "back", "hide", "swipe", "scroll", "mute", "fade"));

    private final String mS;
    private int mPos;
    private boolean mWeb;

    private SelectorParser(String s) {
        mS = s;
    }

    public static Selector parse(String s) throws SelectorException {
        if (s == null || s.trim().isEmpty()) {
            throw new SelectorException("selector vacío");
        }
        SelectorParser p = new SelectorParser(s.trim());
        p.mWeb = p.detectWeb();
        Selector sel = p.selector(false);
        if (p.mPos < p.mS.length()) {
            throw new SelectorException("texto inesperado: " + p.mS.substring(p.mPos));
        }
        return sel;
    }

    /** Pre-escaneo: etiquetas HTML o atributos web fuera de comillas. */
    private boolean detectWeb() {
        StringBuilder word = new StringBuilder();
        char quote = 0;
        for (int i = 0; i <= mS.length(); i++) {
            char c = i < mS.length() ? mS.charAt(i) : ' ';
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
                continue;
            }
            if (Character.isLetterOrDigit(c) || c == '-' || c == '_') {
                word.append(c);
                continue;
            }
            if (word.length() > 0) {
                String raw = word.toString();
                String w = raw.toLowerCase(Locale.ROOT);
                char prev = wordStartPrev(i - word.length());
                boolean isType = prev == 0 || prev == ' ' || prev == '>' || prev == '(';
                boolean isAttr = prev == '[';
                if ((isType && (HTML_ANY.contains(raw) || HTML_CLICK.contains(raw)))
                        || (isAttr && (WEB_ATTRS.contains(w) || w.startsWith("data-")))) {
                    return true;
                }
                word.setLength(0);
            }
        }
        return false;
    }

    private char wordStartPrev(int start) {
        for (int j = start - 1; j >= 0; j--) {
            char c = mS.charAt(j);
            if (c != ' ' || j == start - 1) {
                return c;
            }
        }
        return 0;
    }

    private Selector selector(boolean nested) throws SelectorException {
        List<Step> steps = new ArrayList<>();
        int upward = 0;
        Selector upwardTo = null;
        String action = null;
        char comb = 0;
        while (true) {
            skipSpaces();
            if (mPos >= mS.length() || (nested && peek() == ')')) {
                break;
            }
            Step st = new Step();
            st.combinator = steps.isEmpty() ? 0 : comb;
            boolean any = false;
            // tipo
            if (peek() == '*') {
                mPos++;
                any = true;
            } else if (isIdentStart(peek())) {
                String t = ident();
                String lt = t.toLowerCase(Locale.ROOT);
                // Etiquetas HTML solo en minúsculas; las clases Android empiezan en mayúscula.
                if (HTML_CLICK.contains(t) && mWeb) {
                    st.clickable = true;
                } else if (!(lt.equals("node") || (HTML_ANY.contains(t) && mWeb))) {
                    st.type = t;
                }
                any = true;
            }
            // atributos y pseudoclases
            while (mPos < mS.length()) {
                char c = peek();
                if (c == '[') {
                    attr(st);
                    any = true;
                } else if (c == ':') {
                    mPos++;
                    String name = ident().toLowerCase(Locale.ROOT);
                    if (name.equals("has")) {
                        st.has.add(inner());
                    } else if (name.equals("not")) {
                        st.not.add(inner());
                    } else if (name.equals("has-text")) {
                        st.hasText.add(textArg());
                    } else if (name.equals("upward")) {
                        expect('(');
                        skipSpaces();
                        int start = mPos;
                        while (mPos < mS.length() && Character.isDigit(peek())) {
                            mPos++;
                        }
                        if (mPos > start && peekAfterSpaces() == ')') {
                            upward = Integer.parseInt(mS.substring(start, mPos));
                            skipSpaces();
                            expect(')');
                        } else {
                            mPos = start;
                            upwardTo = selector(true);
                            expect(')');
                        }
                    } else if (ACTIONS.contains(name)) {
                        expect('(');
                        skipSpaces();
                        expect(')');
                        action = name;
                    } else {
                        throw new SelectorException("pseudo no soportado: " + name);
                    }
                    any = true;
                } else {
                    break;
                }
            }
            if (!any) {
                throw new SelectorException("texto inesperado: " + mS.substring(mPos));
            }
            steps.add(st);
            // combinador
            int before = mPos;
            skipSpaces();
            if (mPos >= mS.length() || (nested && peek() == ')')) {
                break;
            }
            char c = peek();
            if (c == '>') {
                mPos++;
                comb = '>';
            } else if (c == '+' || c == '~') {
                throw new SelectorException("combinador no soportado: " + c);
            } else if (c == ',') {
                throw new SelectorException("lista de selectores no soportada");
            } else if (mPos > before) {
                comb = ' ';
            } else {
                throw new SelectorException("texto inesperado: " + mS.substring(mPos));
            }
        }
        if (steps.isEmpty()) {
            throw new SelectorException("selector vacío");
        }
        return new Selector(steps, upward, upwardTo, mWeb, action);
    }

    private Selector inner() throws SelectorException {
        if (mPos >= mS.length() || peek() != '(') {
            throw new SelectorException("falta paréntesis");
        }
        mPos++;
        Selector s = selector(true);
        if (mPos >= mS.length() || peek() != ')') {
            throw new SelectorException("paréntesis sin cerrar");
        }
        mPos++;
        return s;
    }

    private AttrCond textArg() throws SelectorException {
        expect('(');
        int depth = 1;
        int start = mPos;
        while (mPos < mS.length()) {
            char c = peek();
            if (c == '(') {
                depth++;
            } else if (c == ')' && --depth == 0) {
                break;
            }
            mPos++;
        }
        if (mPos >= mS.length()) {
            throw new SelectorException("paréntesis sin cerrar");
        }
        String v = unquote(mS.substring(start, mPos).trim());
        mPos++;
        if (v.startsWith("/") && v.lastIndexOf('/') > 0) {
            return new AttrCond(AttrCond.Field.LINK, AttrCond.Op.REGEX, v, regex(v));
        }
        return new AttrCond(AttrCond.Field.LINK, AttrCond.Op.CONTAINS, v, null);
    }

    private void attr(Step st) throws SelectorException {
        mPos++; // [
        skipSpaces();
        String name = ident().toLowerCase(Locale.ROOT);
        if (name.isEmpty()) {
            throw new SelectorException("atributo vacío");
        }
        skipSpaces();
        AttrCond.Op op = AttrCond.Op.PRESENT;
        String value = null;
        if (mPos < mS.length() && peek() != ']') {
            String ops = mS.startsWith("*=", mPos) ? "*=" : mS.startsWith("^=", mPos) ? "^="
                    : mS.startsWith("$=", mPos) ? "$=" : mS.startsWith("~=", mPos) ? "~="
                    : mS.startsWith("|=", mPos) ? "|=" : mS.startsWith("=", mPos) ? "=" : null;
            if (ops == null) {
                throw new SelectorException("operador inválido en [" + name + "]");
            }
            mPos += ops.length();
            skipSpaces();
            value = attrValue();
            switch (ops) {
                case "*=":
                    op = AttrCond.Op.CONTAINS;
                    break;
                case "^=":
                    op = AttrCond.Op.STARTS;
                    break;
                case "$=":
                    op = AttrCond.Op.ENDS;
                    break;
                case "~=":
                    op = value.startsWith("/") && value.lastIndexOf('/') > 0 ? AttrCond.Op.REGEX : AttrCond.Op.CONTAINS;
                    break;
                case "|=":
                    op = AttrCond.Op.STARTS;
                    break;
                default:
                    op = value.startsWith("/") && value.length() > 2 && value.lastIndexOf('/') > 0
                            && (name.equals("text") || name.equals("desc") || name.equals("id") || name.equals("link"))
                            ? AttrCond.Op.REGEX : AttrCond.Op.EQ;
                    break;
            }
            skipSpaces();
        }
        if (mPos >= mS.length() || peek() != ']') {
            throw new SelectorException("corchete sin cerrar");
        }
        mPos++;
        if (value != null && op != AttrCond.Op.REGEX) {
            value = value.trim();
            if (value.isEmpty()) {
                return; // atributo vacío: se ignora
            }
        }
        AttrCond.Field field;
        switch (name) {
            case "text":
                field = AttrCond.Field.TEXT;
                break;
            case "desc":
            case "aria-label":
            case "title":
            case "alt":
                field = AttrCond.Field.DESC;
                break;
            case "id":
            case "data-testid":
                field = AttrCond.Field.ID;
                break;
            case "cls":
                field = AttrCond.Field.CLS;
                break;
            case "class":
                field = mWeb ? AttrCond.Field.ID : AttrCond.Field.CLS;
                break;
            case "link":
            case "href":
                field = AttrCond.Field.LINK;
                break;
            case "clickable":
                field = AttrCond.Field.CLICKABLE;
                break;
            case "scrollable":
                field = AttrCond.Field.SCROLLABLE;
                break;
            case "role":
                if (value != null) {
                    String r = value.toLowerCase(Locale.ROOT);
                    if (r.equals("button") || r.equals("link")) {
                        st.clickable = true;
                    }
                }
                return;
            default:
                if (name.startsWith("data-") || name.equals("style") || name.equals("src")) {
                    return;
                }
                throw new SelectorException("atributo no soportado: " + name);
        }
        if (field == AttrCond.Field.CLICKABLE || field == AttrCond.Field.SCROLLABLE) {
            st.attrs.add(new AttrCond(field, AttrCond.Op.PRESENT, null, null));
            return;
        }
        if (op == AttrCond.Op.PRESENT) {
            return; // [href] sin valor no es condición útil
        }
        st.attrs.add(new AttrCond(field, op, value, op == AttrCond.Op.REGEX ? regex(value) : null));
    }

    private String attrValue() throws SelectorException {
        if (mPos >= mS.length()) {
            throw new SelectorException("corchete sin cerrar");
        }
        char c = peek();
        if (c == '"' || c == '\'') {
            int close = mS.indexOf(c, mPos + 1);
            if (close < 0) {
                throw new SelectorException("comillas sin cerrar");
            }
            String v = mS.substring(mPos + 1, close);
            mPos = close + 1;
            return v;
        }
        if (c == '/') {
            int close = mS.indexOf(']', mPos);
            int slash = close < 0 ? -1 : mS.lastIndexOf('/', close);
            if (slash <= mPos) {
                throw new SelectorException("regex inválida");
            }
            int end = slash + 1;
            while (end < mS.length() && Character.isLetter(mS.charAt(end))) {
                end++;
            }
            String v = mS.substring(mPos, end);
            mPos = end;
            return v;
        }
        int start = mPos;
        while (mPos < mS.length() && peek() != ']') {
            mPos++;
        }
        return mS.substring(start, mPos);
    }

    private static Pattern regex(String v) throws SelectorException {
        int last = v.lastIndexOf('/');
        String body = v.substring(1, last);
        String flags = v.substring(last + 1);
        if (!flags.isEmpty() && !flags.equals("i")) {
            throw new SelectorException("bandera regex no soportada: " + flags);
        }
        int f = 0;
        if (flags.indexOf('i') >= 0) {
            f |= Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        }
        try {
            return Pattern.compile(body, f);
        } catch (PatternSyntaxException e) {
            throw new SelectorException("regex inválida");
        }
    }

    private static String unquote(String v) {
        if (v.length() >= 2 && (v.charAt(0) == '"' || v.charAt(0) == '\'') && v.charAt(v.length() - 1) == v.charAt(0)) {
            return v.substring(1, v.length() - 1);
        }
        return v;
    }

    private String ident() {
        int start = mPos;
        while (mPos < mS.length()) {
            char c = peek();
            if (Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == '.' || c == '$') {
                mPos++;
            } else {
                break;
            }
        }
        return mS.substring(start, mPos);
    }

    private static boolean isIdentStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private void expect(char c) throws SelectorException {
        if (mPos >= mS.length() || peek() != c) {
            throw new SelectorException(c == ')' ? "paréntesis sin cerrar" : "falta '" + c + "'");
        }
        mPos++;
    }

    private char peek() {
        return mS.charAt(mPos);
    }

    private char peekAfterSpaces() {
        int i = mPos;
        while (i < mS.length() && mS.charAt(i) == ' ') {
            i++;
        }
        return i < mS.length() ? mS.charAt(i) : 0;
    }

    private void skipSpaces() {
        while (mPos < mS.length() && Character.isWhitespace(peek())) {
            mPos++;
        }
    }
}
