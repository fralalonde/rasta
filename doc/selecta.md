# selecta

**Status: reserved word. Not live in bootstrap v0. Parser rejects it and points here.**

Wordplay: sound-system *selecta* picks the right tune for the crowd.

## Leading candidate — pattern matching / dispatch

`selecta` as Rasta's `match`: pick the arm that fits. Wordplay fits: selecta selects.

Draft:

```rasta
fi name = selecta vibe {
    0       => "silence"
    1       => "riddim"
    n if n > 10 => "too loud"
    _       => "one love"
}
```

Open questions: exhaustiveness, guards, destructuring `valahala` values, literal vs binding
ambiguity, compiled as tables or chains.

## Other candidates — keep on the table

- **Module/import selector**: `selecta foo.bar;` picks what enters scope. Weak: "import" is clearer.
- **Dependency/version selector** in `jah`: select which dep version wins. Cute, but
  jah already owns deps and `selecta` reads language-level.
- **Clot dispatcher**: select handler by Clot kind. Subset of pattern matching; no separate word.

## Lean

Pattern matching. Reserve syntax `selecta <expr> { <pattern> => <expr> }`.
Do not build until HM types + `valahala` exist, so destructuring has real data.
