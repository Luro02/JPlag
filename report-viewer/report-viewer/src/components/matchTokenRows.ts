import type { ComparisonToken, Match } from '@jplag/model'
import { getValidatedTiles } from './matchTiles'

export type MatchTokenRow = [first?: ComparisonToken, second?: ComparisonToken]

/** Returns the selected match's token rows when the report provides consistent tile evidence. */
export function getMatchTokenRows(
  match: Match,
  firstTokens: ComparisonToken[],
  secondTokens: ComparisonToken[]
): MatchTokenRow[] | undefined {
  const tiles = getValidatedTiles(match, firstTokens, secondTokens)
  if (!tiles) return undefined

  const rows: MatchTokenRow[] = []
  let first = match.startInFirst.tokenListIndex
  let second = match.startInSecond.tokenListIndex

  function addUnpaired(firstLimit: number, secondLimit: number) {
    // Give each unmatched token its own row, even when both sides have a gap here.
    while (first < firstLimit) rows.push([firstTokens[first++]])
    while (second < secondLimit) rows.push([undefined, secondTokens[second++]])
  }

  for (const tile of tiles) {
    addUnpaired(tile.startOfFirst, tile.startOfSecond)
    for (let offset = 0; offset < tile.length; offset++) {
      rows.push([firstTokens[first++], secondTokens[second++]])
    }
  }
  addUnpaired(match.endInFirst.tokenListIndex + 1, match.endInSecond.tokenListIndex + 1)
  return rows
}
