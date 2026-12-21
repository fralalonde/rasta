package rasta.lang.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import rasta.lang.parser.Token.Type;

class LexerTest {

    @Test
    void lexesCoreTokens() {
        List<Token> tokens = new Lexer("let x = 12 + 3.5; // blaze\n\"one\\nlove\"", "t.rasta").tokenize();
        assertEquals(Type.KW_LET, tokens.get(0).type);
        assertEquals(Type.IDENT, tokens.get(1).type);
        assertEquals(Type.EQ, tokens.get(2).type);
        assertEquals(Type.INT, tokens.get(3).type);
        assertEquals(12L, tokens.get(3).literal);
        assertEquals(Type.PLUS, tokens.get(4).type);
        assertEquals(Type.FLOAT, tokens.get(5).type);
        assertEquals(3.5, tokens.get(5).literal);
        assertEquals(Type.SEMI, tokens.get(6).type);
        assertEquals(Type.STRING, tokens.get(7).type);
        assertEquals("one\nlove", tokens.get(7).literal);
        assertEquals(Type.EOF, tokens.get(8).type);
    }

    @Test
    void lexesTwoCharOperatorsMustNotMerge() {
        List<Token> tokens = new Lexer("== != <= >= && || ! = < >", "t").tokenize();
        assertEquals(Type.EQ_EQ, tokens.get(0).type);
        assertEquals(Type.BANG_EQ, tokens.get(1).type);
        assertEquals(Type.LE, tokens.get(2).type);
        assertEquals(Type.GE, tokens.get(3).type);
        assertEquals(Type.AMP_AMP, tokens.get(4).type);
        assertEquals(Type.PIPE_PIPE, tokens.get(5).type);
        assertEquals(Type.BANG, tokens.get(6).type);
        assertEquals(Type.EQ, tokens.get(7).type);
        assertEquals(Type.LT, tokens.get(8).type);
        assertEquals(Type.GT, tokens.get(9).type);
    }

    @Test
    void skipsShebangLine() {
        List<Token> tokens = new Lexer("#!/usr/bin/env rasta\nprint(1)\n", "script.rasta")
                .tokenize();
        assertEquals(Type.IDENT, tokens.get(0).type);
        assertEquals("print", tokens.get(0).lexeme);
        assertEquals(2, tokens.get(0).line);
        assertEquals(1, tokens.get(0).col);
        assertEquals(Type.EOF, tokens.get(tokens.size() - 1).type);
        assertEquals(3, tokens.get(tokens.size() - 1).line);
    }

    @Test
    void rejectsBadCharacterWithLocation() {
        RastaSyntaxException e = assertThrows(RastaSyntaxException.class,
                () -> new Lexer("let x = 1;\n@", "bad.rasta").tokenize());
        assertTrue(e.getMessage().contains("bad.rasta:2:1"));
    }

    @Test
    void rejectsUnclosedString() {
        RastaSyntaxException e = assertThrows(RastaSyntaxException.class,
                () -> new Lexer("\"no end", "bad.rasta").tokenize());
        assertTrue(e.getMessage().contains("unclosed string"));
    }
}
