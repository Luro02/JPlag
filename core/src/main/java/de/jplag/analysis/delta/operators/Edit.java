package de.jplag.analysis.delta.operators;

// TODO: We can introduce more edits based on the two fundamental ones called Move and Replace,
//
// For consideration would be the following:
// - Addition (Insert would fit better)
// - Deletion (may be called Remove?)
// - Modification
// - Swap
// - Permutation
public sealed interface Edit<T> permits Move, Replace, Swap {
}
