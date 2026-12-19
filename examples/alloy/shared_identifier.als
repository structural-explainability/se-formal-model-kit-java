-- shared_identifier.als
--
-- Example model for se-formal-model-kit-java.
-- Question: does sharing an identifier establish that two component
-- occurrences are the same entity?
--
-- Interpretation:
--   Identifier  an identifier value.
--   Component   a component occurrence. Distinct atoms are distinct
--               occurrences, not necessarily distinct entities.
--   ids         the identifiers recorded for an occurrence.
--   sameAs      the judgment that two occurrences are the same entity.
--               Sameness is modeled by this relation, not by atom identity.
--
-- This model is illustrative and is not tied to a Lean theory.

sig Identifier {}

sig Component {
  ids: some Identifier,
  sameAs: set Component
}

-- sameAs is an equivalence relation on components.
fact SameAsIsEquivalence {
  all c: Component | c in c.sameAs
  sameAs = ~sameAs
  sameAs.sameAs in sameAs
}

-- Occurrences judged the same carry the same identifiers.
fact SameAsPreservesIds {
  all a, b: Component | b in a.sameAs implies a.ids = b.ids
}

-- Two distinct occurrences can share an identifier.
pred TwoComponentsShareId {
  some disj a, b: Component | some (a.ids & b.ids)
}
run TwoComponentsShareId for 3 expect 1

-- Claim: sharing an identifier establishes sameness.
assert SharedIdImpliesSame {
  all disj a, b: Component | some (a.ids & b.ids) implies b in a.sameAs
}
check SharedIdImpliesSame for 3

-- Claim: sameness implies sharing an identifier.
assert SameImpliesSharedId {
  all a, b: Component | b in a.sameAs implies some (a.ids & b.ids)
}
check SameImpliesSharedId for 4

-- Sameness with different identifiers.
pred SameButDifferentIds {
  some disj a, b: Component | b in a.sameAs and a.ids != b.ids
}
run SameButDifferentIds for 4
