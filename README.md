# Formal proof playground

A React and TypeScript playground for propositional logic. Enter a formula, evaluate it, and see which assignments make it true. The results classify the formula as a tautology, contradiction, or contingent statement.

## Run locally

In T3 Code, use **Run playground** or **Build playground** from the project scripts. From a terminal with Node.js 24 LTS, run:

```sh
npm ci
npm run dev
```

Use `npm run build` to type-check and create the static site in `dist/`.

## Angular and Vaadin example

The contact demo pairs a native Angular form with an embedded Vaadin Flow web component. Both use the same Jakarta-annotated DTO, save service, and local database. See the [run instructions and layer responsibilities](vaadin-form-demo/README.md).

## Formula syntax

Use parentheses to group expressions. Variables are case-sensitive, and a formula can use up to eight distinct variables.

| Operator | Keyboard alternative |
| --- | --- |
| ¬ | `!`, `not` |
| ∧ | `&&`, `and` |
| ∨ | `\|\|`, `or` |
| → | `->`, `implies` |
| ↔ | `<->`, `iff` |
| ⊤ and ⊥ | `true` and `false` |

The operators above are listed from highest to lowest precedence. Implication associates to the right, so `P -> Q -> R` means `P -> (Q -> R)`.

## pstack

This workspace uses the [project-local T3 port of pstack](https://github.com/mariusflorescu/pstack-t3). In a new Codex thread, use `$poteto-help` to browse skills or `$setup-pstack` to configure models for workflows that delegate. In Claude Code, use `/poteto-help` or `/setup-pstack`.

To install the project-local skills in a fresh checkout, run:

```sh
npx skills add mariusflorescu/pstack-t3 -a claude-code -a codex --skill "*" -y
```
