<!-- eslint-disable vue/no-v-html -->
<template>
  <div
    ref="lineRef"
    class="col-span-1 col-start-2 row-span-1 flex w-full cursor-default"
    :style="{
      gridRowStart: lineNumber
    }"
  >
    <pre class="code-font print-exact break-child bg-transparent! print:whitespace-pre-wrap"><span
      v-for="(part, index) in displayedParts"
      :key="index"
      :class="{ 'cursor-pointer': part.match }"
      :style="{ background: background(part.match) }"
      :title="attributionTitle(part.match)"
      @click="matchSelected(part.match)"
      v-html="part.line"
    ></span></pre>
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

const emit = defineEmits(['matchSelected'])

function background(match?: MatchInSingleFile) {
  return match ? getMatchColor(0.3, match.match.colorIndex) : undefined
}

function matchSelected(match?: MatchInSingleFile) {
  if (match) {
    emit('matchSelected', match.match)
  }
}

function attributionTitle(match?: MatchInSingleFile): string | undefined {
  const normalizations = match?.match.normalizations ?? []
  const incomplete = match?.match.attributionIncomplete
  if (normalizations.length === 0 && !incomplete) {
    return undefined
  }
  const lines = ['Attributed normalizations', ...normalizations.map((name) => `• ${name}`)]
  if (incomplete) {
    lines.push('Some tokens could not be attributed')
  }
  return lines.join('\n')
}

const lineRef = ref<HTMLElement | null>(null)

interface TextPart {
  line: string
  match?: MatchInSingleFile
}

const displayedParts = computed<TextPart[]>(() => {
  const { line, lineNumber, sourceRegion, matches } = props
  if (!matches.length && !sourceRegion) return [{ line }]

  const template = document.createElement('template')
  template.innerHTML = line
  const walker = document.createTreeWalker(template.content, NodeFilter.SHOW_TEXT)
  const nodes: { text: Text; start: number; end: number }[] = []
  let length = 0
  for (let node = walker.nextNode(); node; node = walker.nextNode()) {
    const text = node as Text
    nodes.push({ text, start: length, end: length + text.length })
    length += text.length
  }
  if (!length) return [{ line: props.line }]

  const source = template.content.textContent ?? ''
  const firstCodeOffset = source.search(/\S/)
  const expandTabs = matches.length > 0 && source.includes('\t')
  const javaTabs = props.javaTabColumns && source.includes('\t')
  const codePoints = props.codePointColumns ? Array.from(source) : undefined

  function toOffset(column: number) {
    const clamped = Math.max(0, column)
    if (javaTabs) return javaSourceOffset(source, clamped)
    if (codePoints) return codePoints.slice(0, clamped).join('').length
    return Math.min(length, clamped)
  }

  // Projected regions take precedence over range-based highlights such as base code.
  let spans = matches
    .map((match) => ({
      match,
      start: Math.max(
        firstCodeOffset,
        lineNumber === match.start ? toOffset(match.startColumn) : 0
      ),
      // The legacy renderer included the end column in its highlight.
      end:
        lineNumber === match.end
          ? toOffset(match.endColumn + (match.displayRegion ? 0 : 1))
          : length
    }))
    .filter(({ start, end }) => firstCodeOffset >= 0 && start < end)
    .sort(
      (a, b) =>
        a.start - b.start ||
        Number(Boolean(b.match.displayRegion)) - Number(Boolean(a.match.displayRegion))
    )

  // Legacy ranges can still color the line when no tile regions are available.
  if (spans.length && spans.every(({ match }) => !match.displayRegion)) {
    const starts = spans.filter(({ start }, index) => start !== spans[index - 1]?.start)
    for (const [index, span] of starts.entries()) span.end = starts[index + 1]?.start ?? length
    starts[0].start = firstCodeOffset
    spans = starts
  }

  const previewStart =
    sourceRegion?.startLine === lineNumber ? toOffset(sourceRegion.startColumn - 1) : 0
  const previewEnd =
    sourceRegion?.endLine === lineNumber ? toOffset(sourceRegion.endColumn - 1) : length
  const boundaries = [
    ...new Set([
      0,
      length,
      previewStart,
      previewEnd,
      ...spans.flatMap(({ start, end }) => [start, end])
    ])
  ].sort((a, b) => a - b)

  const segments: { start: number; end: number; match?: MatchInSingleFile; preview: boolean }[] = []
  for (let i = 1; i < boundaries.length; i++) {
    const start = boundaries[i - 1]
    const end = boundaries[i]
    const covering = spans.filter((span) => span.start <= start && end <= span.end)
    const match = (covering.find((span) => span.match.displayRegion) ?? covering[0])?.match
    const preview = sourceRegion !== undefined && previewStart <= start && end <= previewEnd
    const previous = segments.at(-1)
    if (previous && previous.match?.match === match?.match && previous.preview === preview) {
      previous.end = end
    } else {
      segments.push({ start, end, match, preview })
    }
  }

  return segments.map(({ start, end, match, preview }) => {
    const first = nodes.find((node) => start < node.end)!
    const last = nodes.find((node) => end <= node.end)!
    const range = document.createRange()
    range.setStart(first.text, start - first.start)
    range.setEnd(last.text, end - last.start)
    const fragment = range.cloneContents()

    // A range inside one syntax span omits the enclosing span from the clone.
    const ancestor = range.commonAncestorContainer
    let wrapper = ancestor instanceof Element ? ancestor : ancestor.parentElement
    let content: Node = fragment
    while (wrapper) {
      const syntax = wrapper.cloneNode(false)
      syntax.appendChild(content)
      content = syntax
      wrapper = wrapper.parentElement
    }
    const output = document.createElement('template')
    if (preview) {
      const mark = document.createElement('mark')
      mark.className = 'token-source-highlight'
      mark.appendChild(content)
      content = mark
    }
    output.content.appendChild(content)
    const html = output.innerHTML
    return { line: expandTabs ? html.replaceAll('\t', '    ') : html, match }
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
