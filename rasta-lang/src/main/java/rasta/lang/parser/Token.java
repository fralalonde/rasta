package rasta.lang.parser;

public final class Token {

    public enum Type {
        IDENT, INT, FLOAT, STRING,
        KW_WUK, KW_FIX, KW_VARY, KW_IF, KW_ELSE, KW_TRUE, KW_FALSE, KW_NADA,
        KW_CLOT, KW_CATCH, KW_BLEED, KW_DREAD, KW_SPAWN, KW_RETURN, KW_ENUM, KW_STRUCT,
        // Reserved. Not in bootstrap yet.
        KW_VALAHALA, KW_REF, KW_TRAIT, KW_INTERFACE, KW_GIVE, KW_IS,
        PLUS, MINUS, STAR, SLASH, PERCENT,
        EQ_EQ, BANG_EQ, LT, LE, GT, GE,
        AMP_AMP, PIPE_PIPE, AMP, PIPE, BANG, EQ,
        LPAREN, RPAREN, LBRACE, RBRACE,
        COMMA, SEMI, COLON, DOT,
        EOF
    }

    public final Type type;
    public final String lexeme;
    public final Object literal;
    public final int line;
    public final int col;

    public Token(Type type, String lexeme, Object literal, int line, int col) {
        this.type = type;
        this.lexeme = lexeme;
        this.literal = literal;
        this.line = line;
        this.col = col;
    }

    public boolean is(Type other) {
        return type == other;
    }

    @Override
    public String toString() {
        return type + "(" + lexeme + ")@" + line + ":" + col;
    }
}
