---
name: verify-truth-tables
description: Exhaustively check the playground's assignment coverage, row results, and classification for formulas that isolate each Boolean assignment. Use when changing truthTable or the parser and evaluator it calls.
---

# Verify truth tables

A truth table must list every assignment once and report the formula's value for that assignment. A missing or misread row can hide a counterexample and make a contingent formula appear to be a tautology.

## Run the check

From the repository root, run this command with Node.js 24.22.3. The script uses Node's built-in TypeScript stripping and assertions.

```sh
node .agents/skills/verify-truth-tables/scripts/verify.mjs
```

Expect `Verified 1533 formulas and 262143 rows across arities 0 through 8.`

The script calls the application export `truthTable` in [src/logic.ts](../../../src/logic.ts). For each width from zero through eight, it builds the Cartesian product of Boolean values independently of the application's bit masks. For each possible assignment, it builds a conjunction of literals that is true only for that assignment. It also forces the same formula to be always true and always false. It checks variable columns, assignment coverage and uniqueness, each row result, the true row count, and the classification.

The check uses prefixes of one fixed list of eight case-sensitive variable names. Its formula family uses ASCII negation, conjunction, disjunction, parentheses, and constants. Other formulas, spellings, operators, parser errors, row order, and browser rendering are outside the check.

## Why assignment coverage holds

For any accepted formula with `n` distinct variables, `truthTable` creates one row per index from 0 through `2 ** n - 1`. Column `j` reads bit `n - j - 1` of the index. Given any assignment, sum `2 ** (n - j - 1)` over its true columns. That sum is the unique row index that decodes to the assignment, by uniqueness of binary representation. For zero variables the empty sum is 0, which gives the single empty assignment. The eight-variable limit keeps every index at most 255 and every shift at most seven, so JavaScript's 32-bit bitwise operators preserve all the bits involved.

## Investigate a failure

Start with the formula and assignment in the assertion message. Evaluate the formula for that assignment by hand. A repeated or invalid Boolean vector points to assignment enumeration in `truthTable`. A valid vector with a wrong result points to the variable mapping or to `parse` and its evaluator. Compare the true row count and classification with the formula's expected count. If the generated formula itself disagrees with the expected value, correct the verification script and rerun it.

## Keep the check in sync

Coverage is `truthTable` and the parts of `parse` that handle the generated formula family. The sync commit for [src/logic.ts](../../../src/logic.ts) is `5c9d5c98423be3bc5c9203f2d9fad658b5461222`.

When that code changes, review the diff from the sync commit and rerun the check. Confirm that the script still checks the intended property before advancing the sync commit. In a scratch copy, make the row index ignore its least significant bit to force a duplicate assignment and confirm that the check fails. Restore the scratch source and rerun. Use [`/maintain-formal-verification-skill`](../maintain-formal-verification-skill/SKILL.md) to review changes that landed without a recheck.
