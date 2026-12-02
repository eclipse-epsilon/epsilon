# Logical driver golden corpus

Characterisation tests for `FhirLogicalModelDriver`, written before the
`logical-definition-fold-in` change (tasks 1.1-1.3) against the Ecore-backed driver.
They recorded what the driver did so that the fold-in could be shown to preserve it, and now
run against the HAPI-backed driver of groups 2-4. A golden file is a record of behaviour, not a
statement that the behaviour is right.

The expected files were unchanged by the fold-in except where this README says otherwise
(see "Changes made by the fold-in"): all FSH files and the three `authored-*` cases are
byte-identical to what the Ecore-backed driver wrote.

## Layout

- `corpus/<case>/*.json` - input StructureDefinitions (R4/R5-neutral JSON, parsed in both versions).
- `expected/<case>/{R4,R5}/` - `StructureDefinition-<Name>.json` (from `store()`) and
  `<Name>.fsh` (from `storeFsh()`).
- Cases built through the authoring API instead of from JSON (`authored-ddl`, `authored-dak`,
  `authored-multi-root`) have no `corpus` entry; their inputs are in `LogicalModelAuthoredGoldenTest`.

## Cases

| Case | Covers |
|------|--------|
| `blood-pressure` | the BloodPressure fixture: mappings, a binding, one backbone |
| `backbone` | three levels of backbone nesting, `mustSupport`, `isModifier`, abstract, version |
| `bindings` | all four binding strengths and an unbound element |
| `mappings` | two declared mapping identities, an undeclared one, mapping comments |
| `derived` | `derivation=constraint`, `baseDefinition` is another logical model, differential only |
| `note-extensions` | Logimomo `note-*` extensions (see `LogicalModelNoteRoundTripTest`) |
| `multi-root` | tadpole style: every state/transition a root, prefix is not an element |
| `bare-root-encounter` | logimomo-etl style: one root whose path is the bare model name |
| `authored-*` | examples' ETL authoring style (`addChild`, `bindTo`, ...) |

## Changes made by the fold-in (groups 2-4)

`store()` now writes the held HAPI StructureDefinition instead of rebuilding one from a tree, so
what the loaded definition carries is kept. Ten JSON files changed (R4 and R5 alike), for these reasons:

| Case | Difference | Reason |
|------|------------|--------|
| `note-extensions`, `bare-root-encounter` | the `note-*` extensions are written on the elements that carry them; the synthetic `note:misuse` mapping on the root is gone | the extensions round-trip (task 4.2, design D5); the mapping was an artefact of the old reader (task 4.3) |
| `backbone` | `isModifier: true` is written on `note` | the old writer dropped `isModifier` |
| `mappings` | the `comment` of an element mapping is written | the old writer dropped it |
| `derived` | `type`, `baseDefinition` and `derivation` are those of the input (`.../BloodPressure`, `constraint`); no snapshot is invented | a definition derived from another one is written as held (design D6). Generating its snapshot is task 5.2 |

## Recorded quirks (behaviour pinned on purpose)

Look at the expected files before reading them as a specification. Among others:

- A model that is its own snapshot (its `baseDefinition` is `.../Base`, or absent) is written with
  `snapshot` and `differential` holding the same elements, taken from the snapshot if it has one, else
  from the differential. `kind=logical` is the only kind loaded.
- FSH prints a child's children no deeper than one level (`backbone`: the grandchildren of
  `dose` are printed as `dose.timing`, the great-grandchildren are missing).
- FSH prints a binding line only for a top-level element, not for a child of one
  (`backbone`: the binding on `dose.amount` is missing); mapping comments, `mustSupport`,
  `isModifier`, a root's own cardinality, and mapping identities that are not declared are
  not printed. A mapping identity such as `tadpole-transition-ref` is used as is in
  `Mapping: <Model>To<Identity>`, which is not a valid FSH name (`multi-root`).
- For this corpus the R4 and R5 outputs are byte-identical. The corpus therefore pins both
  versions, but it does not exercise any R4/R5 shape difference.
- The note values are the `note-*` extensions of the elements (`considerations`, `purpose`, `misuse`).

## Regenerating

```
mvn -B -pl bundles/org.eclipse.epsilon.emc.fhir.logical -am test -Dgolden.update=true
```

(use Maven 3.9.x). This replaces the `expected/` directory of every case that runs
instead of comparing it. Then review `git diff test-resources/logical-golden/expected`:
each difference is a change of observable behaviour and needs a reason. A failing golden
comparison prints this command.
