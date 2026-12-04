<!--
  Container containing CodePanels for all of the files in a submission.
-->
<template>
  <ContainerComponent role="region" :aria-labelledby="headingId" class="flex flex-col print:px-1!">
    <div
      class="mb-2 flex gap-y-2 md:mr-2 md:flex-row md:items-center"
      :class="
        bounded ? 'flex-row flex-wrap items-center gap-x-2 max-md:gap-y-1' : 'flex-col gap-x-5'
      "
    >
      <div class="flex grow items-center gap-2">
        <h3
          :id="headingId"
          class="text-left text-lg font-bold"
          :class="{ 'max-md:text-sm': bounded }"
        >
          Files of {{ fileOwnerDisplayName }}:
        </h3>
        <ButtonComponent
          v-if="hasNormalizationAnalysis"
          as="button"
          type="button"
          :aria-label="`View normalization for ${fileOwnerDisplayName}`"
          title="View normalization"
          class="shrink-0 print:hidden"
          @click="(event: MouseEvent) => $emit('openNormalization', event)"
        >
          <FontAwesomeIcon :icon="faClockRotateLeft" aria-hidden="true" />
        </ButtonComponent>
        <ToolTipComponent v-if="canReorderSource" compact class="shrink-0 print:hidden">
          <ButtonComponent
            as="button"
            type="button"
            :aria-label="sourceOrderLabel"
            :aria-pressed="Boolean(reorderedSource)"
            @click="$emit('toggleSourceOrder')"
          >
            <FontAwesomeIcon :icon="faArrowDownWideShort" aria-hidden="true" />
          </ButtonComponent>
          <template #tooltip>{{ sourceOrderLabel }}</template>
        </ToolTipComponent>
      </div>
      <div
        class="text-gray-high-contrast flex items-center gap-x-1"
        :class="{ 'max-md:text-xs': bounded }"
      >
        <MetricIcon class="h-4" :metric="MetricJsonIdentifier.MAXIMUM_LENGTH" />
        <span>{{ tokenCount }} total tokens</span>
      </div>
      <ButtonComponent v-if="allCollapsed" class="space-x-2 print:hidden" @click="expandAll()"
        ><FontAwesomeIcon :icon="faExpandAlt" />
        <p :class="{ 'max-md:sr-only': bounded }">Expand All</p></ButtonComponent
      >
      <ButtonComponent
        v-else
        class="space-x-2 md:max-w-fit print:hidden"
        :class="{ 'w-full': !bounded }"
        @click="collapseAll()"
        ><FontAwesomeIcon :icon="faCompressAlt" />
        <p :class="{ 'max-md:sr-only': bounded }">Collapse All</p></ButtonComponent
      >
    </div>

    <ScrollableComponent
      ref="scrollContainer"
      class="grow"
      :class="{ 'min-h-0 max-md:overflow-y-auto! print:overflow-y-visible!': bounded }"
    >
      <VueDraggableNext @update="emitFileMoving()">
        <CodePanel
          v-for="file in sortedFiles"
          :key="file.fileName"
          :ref="
            (el) => {
              if (el) codePanels[file.fileName] = el as CodePanelType
              else delete codePanels[file.fileName]
            }
          "
          :file="file"
          :original-lines="reorderedSource?.get(file.fileName)"
          :matches="displayMatches(file.fileName)"
          :highlight-language="highlightLanguage"
          :source-region="sourceRegion?.file === file.fileName ? sourceRegion : undefined"
          class="mt-1 first:mt-0"
          :base-code-matches="
            reorderedSource?.has(file.fileName)
              ? []
              : baseCodeMatches.filter((match) => match.fileName === file.fileName)
          "
          @match-selected="(match: Match) => $emit('matchSelected', match)"
        />
      </VueDraggableNext>
    </ScrollableComponent>
  </ContainerComponent>
</template>

<script setup lang="ts">
import {
  type ComparisonSubmissionFile,
  type MatchInSingleFile,
  type Language,
  type Match,
  type BaseCodeMatch,
  type NormalizationRegion,
  MetricJsonIdentifier
} from '@jplag/model'
import CodePanel from './CodePanel.vue'
import {
  ContainerComponent,
  ScrollableComponent,
  ButtonComponent,
  ToolTipComponent
} from '../../base'
import { VueDraggableNext } from 'vue-draggable-next'
import { computed, nextTick, ref, useId, type PropType, type Ref } from 'vue'
import { FontAwesomeIcon } from '@fortawesome/vue-fontawesome'
import {
  faArrowDownWideShort,
  faClockRotateLeft,
  faCompressAlt,
  faExpandAlt
} from '@fortawesome/free-solid-svg-icons'
import { FileSortingOptions } from './FileSortingOptions'
import MetricIcon from '../MetricIcon.vue'

const sourceOrderLabel = 'Align with token stream'

const props = defineProps({
  /**
   * Files of the submission.
   */
  files: {
    type: Array<ComparisonSubmissionFile>,
    required: true
  },
  /**
   * Matches of submission.
   */
  matches: {
    type: Map<string, MatchInSingleFile[]>,
    required: true
  },
  sourceMatches: { type: Map<string, MatchInSingleFile[]>, default: undefined },
  /**
   * Name of the owner of the files.
   */
  fileOwnerDisplayName: {
    type: String,
    required: true
  },
  /**
   * Language of the files.
   */
  highlightLanguage: {
    type: String as PropType<Language>,
    required: true
  },
  /**
   * Base code matches of the submission.
   */
  baseCodeMatches: {
    type: Array as PropType<BaseCodeMatch[]>,
    required: true
  },
  fileSorting: {
    type: Number as PropType<FileSortingOptions>,
    default: FileSortingOptions.ALPHABETICAL
  },
  sourceRegion: { type: Object as PropType<NormalizationRegion>, default: undefined },
  bounded: { type: Boolean, default: false },
  canReorderSource: { type: Boolean, default: false },
  reorderedSource: {
    type: Map<string, (number | undefined)[]>,
    default: undefined
  },
  hasNormalizationAnalysis: { type: Boolean, default: false }
})

const emit = defineEmits(['matchSelected', 'filesMoved', 'openNormalization', 'toggleSourceOrder'])
const headingId = useId()
const matchesPerFile = computed(() => {
  const matches: Record<string, MatchInSingleFile[]> = {}
  for (const file of props.files) {
    matches[file.fileName] = !props.matches.get(file.fileName)
      ? []
      : (props.matches.get(file.fileName) as MatchInSingleFile[])
  }
  return matches
})

function displayMatches(file: string): MatchInSingleFile[] {
  const matches = props.sourceMatches
    ? (props.sourceMatches.get(file) ?? [])
    : matchesPerFile.value[file]
  // Fallback ranges refer to the original file and cannot identify excerpts.
  return props.reorderedSource?.has(file) ? matches.filter((match) => match.displayRegion) : matches
}

const sortedFiles: Ref<ComparisonSubmissionFile[]> = ref([])
// eslint-disable-next-line vue/no-setup-props-reactivity-loss
sortFiles(props.fileSorting)

function sortFiles(fileSorting: FileSortingOptions) {
  switch (fileSorting) {
    case FileSortingOptions.ALPHABETICAL: {
      sortedFiles.value = Array.from(props.files).sort((a, b) =>
        a.fileName.localeCompare(b.fileName)
      )
      break
    }

    case FileSortingOptions.MATCH_SIZE: {
      const largestMatch: Record<string, number> = {}
      for (const file of props.files) {
        largestMatch[file.fileName] = Math.max(
          ...matchesPerFile.value[file.fileName].map((match) => match.length)
        )
      }
      sortedFiles.value = Array.from(props.files).sort(
        (a, b) => largestMatch[b.fileName] - largestMatch[a.fileName]
      )
      break
    }

    case FileSortingOptions.MATCH_COUNT: {
      const matchCount: Record<string, number> = {}
      for (const file of props.files) {
        matchCount[file.fileName] = matchesPerFile.value[file.fileName].length
      }
      sortedFiles.value = Array.from(props.files).sort(
        (a, b) => matchCount[b.fileName] - matchCount[a.fileName]
      )
      break
    }

    case FileSortingOptions.MATCH_COVERAGE: {
      const matchCoverage: Record<string, number> = {}
      for (const file of props.files) {
        const matches = matchesPerFile.value[file.fileName]
        const totalTokens = matches.reduce((acc, match) => acc + match.length, 0)
        matchCoverage[file.fileName] =
          totalTokens / (file.tokenCount > 0 ? file.tokenCount : Infinity)
      }
      sortedFiles.value = Array.from(props.files).sort(
        (a, b) => matchCoverage[b.fileName] - matchCoverage[a.fileName]
      )
      break
    }
  }
}

const shouldEmitFileMoving = ref(true)

function emitFileMoving() {
  if (!shouldEmitFileMoving.value) {
    return
  }
  emit('filesMoved')
}

type CodePanelType = InstanceType<typeof CodePanel>
const codePanels: Ref<Record<string, CodePanelType>> = ref({})
const scrollContainer: Ref<InstanceType<typeof ScrollableComponent> | null> = ref(null)

const tokenCount = computed(() => {
  return props.files.reduce((acc, file) => (file.tokenCount ?? 0) + acc - 1, 0)
})

/**
 * Scrolls to the given file and line in the container.
 * @param file Name of the file to scroll to.
 * @param line Line to scroll to.
 * @param revealRegion Bring the highlighted token into view when it is offscreen.
 */
async function scrollTo(file: string, line: number, revealRegion = false) {
  const panel = codePanels.value[file]
  if (!panel) return

  panel.expand()
  await nextTick()
  const scrollBox = scrollContainer.value?.getRoot()
  const target = panel.getSourceRect(line, revealRegion)
  if (!scrollBox || !target) return

  const viewport = scrollBox.getBoundingClientRect()
  if (!revealRegion || target.top < viewport.top || target.bottom > viewport.bottom) {
    scrollBox.scrollTop += target.top - viewport.top - scrollBox.clientHeight / 3
  }
}

function sourceScrollBox() {
  // Narrow panes can be clipped by an ancestor that owns the scroll offset.
  let element = scrollContainer.value?.getRoot()
  while (element) {
    if (
      element.scrollHeight > element.clientHeight &&
      /^(auto|scroll|hidden)$/.test(getComputedStyle(element).overflowY)
    ) {
      return element
    }
    element = element.parentElement ?? undefined
  }
  return undefined
}

type SourcePosition = { file: string; line: number; offset: number; tokenIndex?: number }

function getSourcePosition(
  tokenLines: { file: string; line: number; tokenIndex: number }[] = []
): SourcePosition | undefined {
  const viewport = sourceScrollBox()?.getBoundingClientRect()
  if (!viewport) return undefined

  let closest: SourcePosition | undefined
  let distance = Infinity
  const middle = (viewport.top + viewport.bottom) / 2
  for (const token of tokenLines) {
    const panel = codePanels.value[token.file]
    if (!panel || panel.isCollapsed()) continue
    const rect = panel.getSourceRect(token.line, false)
    if (!rect || rect.bottom <= viewport.top || rect.top >= viewport.bottom) continue
    const candidateDistance = Math.abs((rect.top + rect.bottom) / 2 - middle)
    if (candidateDistance < distance) {
      distance = candidateDistance
      closest = { ...token, offset: rect.top - viewport.top }
    }
  }
  if (closest) return closest

  for (const [file, panel] of Object.entries(codePanels.value)) {
    const visible = panel.getVisibleSourceLine(viewport)
    if (!visible) continue
    if (visible.distance < distance) {
      distance = visible.distance
      closest = { file, line: visible.line, offset: visible.top - viewport.top }
    }
  }
  return closest
}

function restoreSourcePosition(position: SourcePosition, displayedLine?: number) {
  const panel = codePanels.value[position.file]
  const scrollBox = sourceScrollBox()
  if (!panel || !scrollBox) return

  let line = displayedLine ?? position.line
  const preview = props.reorderedSource?.get(position.file)
  if (displayedLine === undefined && preview) {
    let nearest = Infinity
    for (const [index, original] of preview.entries()) {
      if (original === undefined) continue
      const distance = Math.abs(original - position.line)
      if (distance < nearest) {
        nearest = distance
        line = index + 1
      }
      if (distance === 0) break
    }
  }

  const rect = panel.getSourceRect(line, false)
  if (rect)
    scrollBox.scrollTop += rect.top - scrollBox.getBoundingClientRect().top - position.offset
}

/**
 * Collapses all the code panels.
 */
function collapseAll() {
  for (const codePanel of Object.values(codePanels.value)) {
    codePanel.collapse()
  }
}

/**
 * Expands all the code panels.
 */
function expandAll() {
  for (const codePanel of Object.values(codePanels.value)) {
    codePanel.expand()
  }
}

const allCollapsed = computed(() => {
  for (const codePanel of Object.values(codePanels.value)) {
    if (!codePanel.isCollapsed()) {
      return false
    }
  }
  return true
})

defineExpose({
  scrollTo,
  getSourcePosition,
  restoreSourcePosition,
  sortFiles
})
</script>
