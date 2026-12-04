import type { ComparisonToken, Match } from '@jplag/model'

export type MatchTokenRow = [first?: ComparisonToken, second?: ComparisonToken]

/** Returns the selected match's token rows when the report provides consistent tile evidence. */
export function getMatchTokenRows(
  match: Match,
  firstTokens: ComparisonToken[],
  secondTokens: ComparisonToken[]
): MatchTokenRow[] | undefined {
  const { tiles } = match
  if (!Array.isArray(tiles) || !tiles.length) return undefined

  const firstStart = match.startInFirst.tokenListIndex
  const secondStart = match.startInSecond.tokenListIndex
  const firstEnd = match.endInFirst.tokenListIndex + 1
  const secondEnd = match.endInSecond.tokenListIndex + 1
  if (
    !isTokenRange(firstTokens, firstStart, firstEnd, match.lengthOfFirst) ||
    !isTokenRange(secondTokens, secondStart, secondEnd, match.lengthOfSecond)
  )
    return undefined

  let first = firstStart
  let second = secondStart
  for (const tile of tiles) {
    if (!tile) return undefined
    const { startOfFirst, startOfSecond, length } = tile
    if (
      !Number.isSafeInteger(length) ||
      length < 1 ||
      !Number.isSafeInteger(startOfFirst) ||
      startOfFirst < first ||
      !Number.isSafeInteger(startOfSecond) ||
      startOfSecond < second
    )
      return undefined

    first = startOfFirst + length
    second = startOfSecond + length
    if (first > firstEnd || second > secondEnd) return undefined
  }

  const rows: MatchTokenRow[] = []
  first = firstStart
  second = secondStart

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
  addUnpaired(firstEnd, secondEnd)
  return rows
}

function isTokenRange(tokens: ComparisonToken[], start: number, end: number, length: number) {
  if (
    !Number.isSafeInteger(start) ||
    !Number.isSafeInteger(end) ||
    start < 0 ||
    start >= end ||
    end > tokens.length ||
    end - start !== length
  )
    return false

  for (let index = start; index < end; index++) {
    if (tokens[index]?.index !== index) return false
  }
  return true
}
