import type { ComparisonToken, Match } from '@jplag/model'

/** Checks that tile offsets refer to the final token streams in the order used for matching. */
export function getValidatedTiles(
  match: Match,
  firstTokens: ComparisonToken[],
  secondTokens: ComparisonToken[]
) {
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

  return tiles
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
