import {
  MatchInSingleFile,
  type ComparisonToken,
  type Match,
  type NormalizationRegion
} from '@jplag/model'
import { getValidatedTiles } from './matchTiles'

type MatchesByFile = Map<string, MatchInSingleFile[]>
type RepeatedLines = ReadonlyMap<string, ReadonlySet<number>>
type TileOwner = { match: Match; order: number }
type LineToken = { start: number; end: number; owner?: TileOwner }

/** Projects exact tokens onto the original source while keeping each region linked to its match. */
export function getMatchSourceRegions(
  matches: Match[],
  firstTokens: ComparisonToken[],
  secondTokens: ComparisonToken[],
  repeatedLines: [first?: RepeatedLines, second?: RepeatedLines] = []
): [MatchesByFile, MatchesByFile] {
  const first: MatchesByFile = new Map()
  const second: MatchesByFile = new Map()
  const firstOwners = new Map<number, TileOwner>()
  const secondOwners = new Map<number, TileOwner>()

  for (const [order, match] of matches.entries()) {
    const tiles = getValidatedTiles(match, firstTokens, secondTokens)
    if (!tiles) {
      add(first, new MatchInSingleFile(match, 1))
      add(second, new MatchInSingleFile(match, 2))
      continue
    }

    const firstOwnerCount = firstOwners.size
    const secondOwnerCount = secondOwners.size
    for (const tile of tiles) {
      const owner = { match, order }
      for (let offset = 0; offset < tile.length; offset++) {
        const firstToken = firstTokens[tile.startOfFirst + offset]
        const secondToken = secondTokens[tile.startOfSecond + offset]
        if (firstToken.region && !firstToken.fileEnd) firstOwners.set(firstToken.index, owner)
        if (secondToken.region && !secondToken.fileEnd) secondOwners.set(secondToken.index, owner)
      }
    }
    if (firstOwners.size === firstOwnerCount) add(first, new MatchInSingleFile(match, 1))
    if (secondOwners.size === secondOwnerCount) add(second, new MatchInSingleFile(match, 2))
  }
  addTileRegions(first, firstTokens, firstOwners, 1, repeatedLines[0])
  addTileRegions(second, secondTokens, secondOwners, 2, repeatedLines[1])
  return [first, second]
}

function addTileRegions(
  files: MatchesByFile,
  tokens: ComparisonToken[],
  owners: Map<number, TileOwner>,
  side: 1 | 2,
  repeatedLines?: RepeatedLines
) {
  const filesByLine = new Map<string, Map<number, LineToken[]>>()
  for (const token of tokens) {
    const { region } = token
    if (!region || token.fileEnd) continue

    let lines = filesByLine.get(region.file)
    if (!lines) {
      lines = new Map()
      filesByLine.set(region.file, lines)
    }

    for (let line = region.startLine; line <= region.endLine; line++) {
      const start = line === region.startLine ? region.startColumn : 1
      const end = line === region.endLine ? region.endColumn : Infinity
      if (start >= end) continue

      const part = { start, end, owner: owners.get(token.index) }
      const parts = lines.get(line)
      if (parts) parts.push(part)
      else lines.set(line, [part])
    }
  }

  for (const [file, lines] of filesByLine) {
    const repeated = repeatedLines?.get(file)
    let previousLine = 0
    let previousEndOwner: TileOwner | undefined
    for (const [line, parts] of [...lines].sort(([first], [second]) => first - second)) {
      // An excerpt can include code whose tokens belong to a different visit to this line.
      const highlights = highlightLine(parts, !repeated?.has(line))
      const first = highlights[0]

      // These are neighboring lines with token regions. Only bridge the gap
      // when the same tile reaches both edges, so intervening tokens block it.
      if (first?.start === 1 && first.owner === previousEndOwner && line > previousLine + 1) {
        const region: NormalizationRegion = {
          file,
          startLine: previousLine + 1,
          endLine: line - 1,
          startColumn: 1,
          endColumn: Infinity
        }
        add(files, new MatchInSingleFile(first.owner.match, side, region))
      }

      for (const { owner, start, end } of highlights) {
        const region: NormalizationRegion = {
          file,
          startLine: line,
          endLine: line,
          startColumn: start,
          endColumn: end
        }
        add(files, new MatchInSingleFile(owner.match, side, region))
      }

      const last = highlights.at(-1)
      previousEndOwner = last?.end === Infinity ? last.owner : undefined
      previousLine = line
    }
  }
}

function highlightLine(tokens: LineToken[], extend: boolean) {
  if (!tokens.some(({ owner }) => owner)) return []

  // A distinct unpaired token stays clear even if a broader matched token overlaps it.
  tokens.sort((a, b) => (a.owner?.order ?? -1) - (b.owner?.order ?? -1))
  const boundaries = [
    ...new Set([1, Infinity, ...tokens.flatMap(({ start, end }) => [start, end])])
  ].sort((a, b) => a - b)
  const segments = boundaries.slice(1).map((end, index) => {
    const start = boundaries[index]
    const token = tokens.find((entry) => entry.start <= start && end <= entry.end)
    return { start, end, token }
  })

  const highlights: { owner: TileOwner; start: number; end: number }[] = []
  for (const [index, { start, end, token }] of segments.entries()) {
    // Text with no token can extend a highlight on either side. Keep a gap
    // between distinct tiles of the same match.
    const left = segments[index - 1]?.token?.owner
    const right = segments[index + 1]?.token?.owner
    const betweenTiles = left && right && left.match === right.match && left !== right
    const owner = token ? token.owner : extend && !betweenTiles ? (left ?? right) : undefined
    if (!owner) continue

    const previous = highlights.at(-1)
    if (previous?.owner === owner && previous.end === start) previous.end = end
    else highlights.push({ owner, start, end })
  }
  return highlights
}

function add(files: MatchesByFile, span: MatchInSingleFile) {
  const spans = files.get(span.fileName)
  if (spans) spans.push(span)
  else files.set(span.fileName, [span])
}
