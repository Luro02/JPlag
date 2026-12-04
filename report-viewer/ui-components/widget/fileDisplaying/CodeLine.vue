<!-- eslint-disable vue/no-v-html -->
<template>
  <div
    ref="lineRef"
    class="col-span-1 col-start-2 row-span-1 flex w-full cursor-default"
    :class="{ 'cursor-pointer': matches.length > 0 }"
    :style="{
      gridRowStart: lineNumber
    }"
  >
    <div
      v-for="(part, index) in displayedParts"
      :key="index"
      class="print-exact h-full last:flex-1"
      :style="{
        background:
          part.match != undefined
            ? getMatchColor(0.3, part.match.match.colorIndex)
            : 'hsla(0, 0%, 0%, 0)'
      }"
      :title="transformationTitle(part.match)"
      @click="matchSelected(part.match)"
    >
      <pre
        class="code-font print-exact break-child bg-transparent! print:whitespace-pre-wrap"
        v-html="part.line"
      ></pre>
    </div>
  </div>
</template>

<script setup lang="ts">
import type { MatchInSingleFile, NormalizationRegion } from '@jplag/model'
import { getMatchColor } from './MatchColors'
import { computed, ref, type PropType } from 'vue'

const props = defineProps({
  sourceRegion: { type: Object as PropType<NormalizationRegion>, default: undefined },
  codePointColumns: { type: Boolean, default: false },
  javaTabColumns: { type: Boolean, default: false },
  lineNumber: {
    type: Number,
    required: true
  },
  line: {
    type: String,
    required: true
  },
  matches: {
    type: Array<MatchInSingleFile>,
    required: true
  }
})

//console.debug(props.matches.map(match => match.match.colorIndex))

const emit = defineEmits(['matchSelected'])

function matchSelected(match?: MatchInSingleFile) {
  if (match) {
    emit('matchSelected', match.match)
  }
}

function transformationTitle(match?: MatchInSingleFile): string | undefined {
  const transformations = match?.transformations ?? []
  if (transformations.length === 0) {
    return undefined
  }
  return ['Associated transformations', ...transformations.map((name) => `• ${name}`)].join('\n')
}

const lineRef = ref<HTMLElement | null>(null)

interface TextPart {
  line: string
  match?: MatchInSingleFile
}
let lineIndex = ref(0)
let colIndex = ref(0)

function computeTextParts() {
  if (props.matches.length == 0) {
    return [{ line: props.line }]
  }

  const sortedMatches = Array.from(props.matches)
    .sort((a, b) => a.startColumn - b.startColumn)
    .sort((a, b) => a.start - b.start)
  let lineParts: {
    start: number
    end: number
    match?: MatchInSingleFile
  }[] = []

  if (sortedMatches[0].start == props.lineNumber && sortedMatches[0].startColumn > 0) {
    const end = sortedMatches[0].startColumn - 1
    lineParts.push({ start: 0, end: end })
  }

  const start = sortedMatches[0].start == props.lineNumber ? sortedMatches[0].startColumn : 0
  const end =
    sortedMatches[0].end == props.lineNumber ? sortedMatches[0].endColumn : props.line.length
  lineParts.push({ start: start, end: end, match: sortedMatches[0] })

  let matchIndex = 1
  while (matchIndex < sortedMatches.length) {
    const match = sortedMatches[matchIndex]
    const prevMatchPart = lineParts[matchIndex - 1]
    if (prevMatchPart.end + 1 < match.startColumn) {
      const end = match.startColumn - 1
      lineParts.push({ start: prevMatchPart.end + 1, end: end })
    }
    const end = match.end == props.lineNumber ? match.endColumn : props.line.length
    lineParts.push({ start: match.startColumn, end: end, match })
    matchIndex++
  }

  if (lineParts[lineParts.length - 1].end < props.line.length) {
    lineParts.push({ start: lineParts[lineParts.length - 1].end + 1, end: props.line.length })
  }

  let textParts: TextPart[] = []
  lineIndex.value = 0
  colIndex.value = 0

  for (const matchPart of lineParts) {
    const line = getNextLinePartTillColumn(matchPart.end)
    textParts.push({ line, match: matchPart.match })
  }

  return textParts
}

const textParts = computeTextParts()
const expandTabs = computed(() => props.matches.length > 0 && props.line.includes('\t'))
const ordinaryParts = computed(() =>
  expandTabs.value
    ? textParts.map((part) => ({ ...part, line: part.line.replaceAll('\t', '    ') }))
    : textParts
)

const displayedParts = computed(() => {
  const region = props.sourceRegion
  if (!region) return ordinaryParts.value

  let start = props.lineNumber === region.startLine ? region.startColumn - 1 : 0
  let end = props.lineNumber === region.endLine ? region.endColumn - 1 : Infinity
  if (props.javaTabColumns && props.line.includes('\t')) {
    const template = document.createElement('template')
    template.innerHTML = props.line
    const source = template.content.textContent ?? ''
    start = javaSourceOffset(source, start)
    end = javaSourceOffset(source, end)
  }

  let offset = 0
  return textParts.map((part) => {
    const template = document.createElement('template')
    // The line already contains escaped source and syntax spans. Count text, not markup.
    template.innerHTML = part.line
    const walker = document.createTreeWalker(template.content, NodeFilter.SHOW_TEXT)
    const nodes: Text[] = []
    while (walker.nextNode()) nodes.push(walker.currentNode as Text)

    for (const node of nodes) {
      const codePoints = props.codePointColumns ? Array.from(node.data) : undefined
      const length = codePoints?.length ?? node.data.length
      const from = Math.max(0, start - offset)
      const to = Math.min(length, end - offset)
      offset += length
      if (from >= to) continue

      const slice = (begin: number, end?: number) =>
        codePoints ? codePoints.slice(begin, end).join('') : node.data.slice(begin, end)
      const mark = document.createElement('mark')
      mark.className = 'token-source-highlight'
      mark.textContent = slice(from, to)
      node.replaceWith(slice(0, from), mark, slice(to))
    }
    // Expand tabs after placing the mark so one source tab still counts as one column.
    const html = template.innerHTML
    return { ...part, line: expandTabs.value ? html.replaceAll('\t', '    ') : html }
  })
})

function javaSourceOffset(source: string, column: number) {
  // javac reports tab stops every eight columns. The viewer expands tabs after marking the source.
  let current = 0
  let offset = 0
  while (offset < source.length && current < column) {
    current += source[offset] === '\t' ? 8 - (current % 8) : 1
    offset++
  }
  return offset
}

function getNextLinePartTillColumn(endCol: number) {
  let part = ''
  while (colIndex.value <= endCol && lineIndex.value < props.line.length) {
    // spans from highlighting do not count as characters in the code
    if (props.line[lineIndex.value] == '<') {
      while (props.line[lineIndex.value] != '>') {
        part += props.line[lineIndex.value]
        lineIndex.value++
      }
      part += props.line[lineIndex.value]
      lineIndex.value++
    } else if (props.line[lineIndex.value] == '&') {
      // html escape characters for e.g. <,>,&
      while (props.line[lineIndex.value] != ';') {
        part += props.line[lineIndex.value]
        lineIndex.value++
      }
      part += props.line[lineIndex.value]
      lineIndex.value++
      colIndex.value++
    } else {
      part += props.line[lineIndex.value]
      lineIndex.value++
      colIndex.value++
    }
  }
  return part
}
defineExpose({
  getLineRect: () => lineRef.value?.getBoundingClientRect(),
  getSourceMark: () => lineRef.value?.querySelector('mark.token-source-highlight')
})
</script>

<style scoped>
:deep(.token-source-highlight) {
  background: #facc15;
  color: #111827;
}
.code-font {
  font-family: 'JetBrains Mono NL', monospace !important;
}

@media print {
  .break-child *,
  .break-child {
    word-break: break-word;
  }
}
</style>
