<!--
  A view displaying the .json file of a comparison from a JPlag report.
-->
<template>
  <div
    class="grid min-h-0 grid-cols-1 md:overflow-hidden print:grid-cols-2"
    :class="
      showTokenPanel
        ? 'grid-rows-[auto_minmax(5.5rem,1fr)_minmax(5.5rem,1fr)_auto] gap-2 max-md:h-[calc(100dvh-3.5rem)] max-md:flex-none md:grid-cols-[minmax(0,1fr)_clamp(12rem,24vw,20rem)_minmax(0,1fr)] md:grid-rows-[auto_minmax(0,1fr)]'
        : 'grid-rows-[min-content_auto_auto] gap-5 md:grid-cols-2 md:grid-rows-[auto_1fr]'
    "
  >
    <ContainerComponent class="col-span-full row-start-1">
      <span class="flex items-center"
        ><BackButton />
        <h2 class="flex-1 text-2xl">
          Comparison:
          {{ reportStore().getDisplayName(comparison.firstSubmissionId) }}
          -
          {{ reportStore().getDisplayName(comparison.secondSubmissionId) }}
        </h2>
        <ToolTipComponent
          direction="left"
          class="hidden md:block print:hidden"
          :show-info-symbol="false"
        >
          <template #tooltip>
            <p class="text-sm whitespace-pre">
              Printing works best in landscape mode on Chromium based browsers
            </p>
          </template>
          <template #default>
            <ButtonComponent
              class="hidden h-10 w-10 items-center justify-center md:flex"
              @click="print()"
            >
              <FontAwesomeIcon class="text-2xl" :icon="faPrint" />
            </ButtonComponent>
          </template>
        </ToolTipComponent>
      </span>
      <div
        class="flex flex-col gap-x-10 gap-y-2 md:flex-row"
        :class="{ 'max-md:gap-y-0': showTokenPanel }"
      >
        <span class="flex items-center gap-x-1">
          <MetricIcon class="h-3" :metric="MetricJsonIdentifier.AVERAGE_SIMILARITY" />
          <TextInformation label="Average Similarity" class="font-bold">{{
            MetricTypes.AVERAGE_SIMILARITY.format(
              comparison.similarities[MetricTypes.AVERAGE_SIMILARITY.identifier]
            )
          }}</TextInformation>
        </span>

        <TextInformation
          :label="`Similarity ${reportStore().getDisplayName(comparison.firstSubmissionId)}`"
          tooltip-side="right"
        >
          <template #default>{{ (comparison.firstSimilarity * 100).toFixed(2) }}%</template>
          <template #tooltip
            ><div class="text-sm whitespace-pre">
              <p>
                Percentage of code from
                {{ reportStore().getDisplayName(comparison.firstSubmissionId) }} that was found in
                the code of {{ reportStore().getDisplayName(comparison.secondSubmissionId) }}.
              </p>
              <p>
                The numbers might not be symmetric, due to the submissions having different lengths.
              </p>
            </div></template
          >
        </TextInformation>
        <TextInformation
          :label="`Similarity ${reportStore().getDisplayName(comparison.secondSubmissionId)}`"
          tooltip-side="right"
          ><template #default>{{ (comparison.secondSimilarity * 100).toFixed(2) }}%</template>
          <template #tooltip
            ><div class="text-sm whitespace-pre">
              <p>
                Percentage of code from
                {{ reportStore().getDisplayName(comparison.secondSubmissionId) }} that was found in
                the code of {{ reportStore().getDisplayName(comparison.firstSubmissionId) }}.
              </p>
              <p>
                The numbers might not be symmetric, due to the submissions having different lengths.
              </p>
            </div></template
          ></TextInformation
        >
      </div>
      <div v-show="!inspectedSubmission">
        <MatchList
          ref="matchList"
          :display-name1="reportStore().getDisplayName(comparison.firstSubmissionId)"
          :display-name2="reportStore().getDisplayName(comparison.secondSubmissionId)"
          :matches="comparison.allMatches"
          :basecode-in-first="firstBaseCodeMatches"
          :basecode-in-second="secondBaseCodeMatches"
          :selected-match="showTokenPanel ? activeMatch : undefined"
          @match-selected="(match, focusTokens) => showMatch(match, undefined, focusTokens)"
        />
        <OptionsSelectorComponent
          ref="sortingOptionSelector"
          class="mt-2 print:hidden"
          title="File Sorting:"
          :labels="sortingOptions.map((o) => fileSortingTooltips[o])"
          :default-selected="sortingOptions.indexOf(uiStore().fileSorting)"
          @selection-changed="(index: number) => changeFileSorting(index)"
        />
      </div>
    </ContainerComponent>
    <NormalizationInspector
      v-if="normalizationAnalysis && inspectedSubmission && inspectedSubmissionId"
      :key="inspectedSubmissionId"
      :analysis="normalizationAnalysis"
      :submission="inspectedSubmission"
      :files="reportStore().getSubmissionFiles(inspectedSubmissionId)"
      :language="reportStore().getCliOptions().language"
      class="col-span-full row-start-2 overflow-auto"
    >
      <template #navigation>
        <div class="mb-2 flex flex-wrap items-center justify-between gap-2">
          <h3 class="font-bold">
            Normalization for {{ reportStore().getDisplayName(inspectedSubmissionId) }}
          </h3>
          <button
            ref="closeInspectorButton"
            type="button"
            class="cursor-pointer rounded border px-2 py-1 text-sm hover:bg-gray-200 dark:hover:bg-gray-700"
            @click="closeNormalizationInspector"
          >
            Back to comparison
          </button>
        </div>
      </template>
    </NormalizationInspector>
    <div ref="styleholder" class="col-span-0 row-span-0"></div>
    <FilesContainer
      v-show="!inspectedSubmission"
      :key="comparison.firstSubmissionId"
      ref="panel1"
      :files="comparison.filesOfFirstSubmission"
      :matches="comparison.matchesInFirstSubmission"
      :source-matches="projectedSourceMatches?.[0]"
      :file-owner-display-name="reportStore().getDisplayName(comparison.firstSubmissionId)"
      :highlight-language="reportStore().getCliOptions().language"
      :base-code-matches="firstBaseCodeMatches"
      :file-sorting="uiStore().fileSorting"
      :source-region="sourceRegions[0]"
      :bounded="Boolean(tokenRows)"
      :has-normalization-analysis="hasNormalizationAnalysis(comparison.firstSubmissionId)"
      class="col-start-1 row-start-2 flex flex-col overflow-hidden"
      @match-selected="(match) => showMatch(match, 'first')"
      @files-moved="filesMoved()"
      @open-normalization="
        (event) => openNormalizationInspector(comparison.firstSubmissionId, event)
      "
    />
    <FilesContainer
      v-show="!inspectedSubmission"
      :key="comparison.secondSubmissionId"
      ref="panel2"
      :files="comparison.filesOfSecondSubmission"
      :matches="comparison.matchesInSecondSubmissions"
      :source-matches="projectedSourceMatches?.[1]"
      :file-owner-display-name="reportStore().getDisplayName(comparison.secondSubmissionId)"
      :highlight-language="reportStore().getCliOptions().language"
      :base-code-matches="secondBaseCodeMatches"
      :file-sorting="uiStore().fileSorting"
      :source-region="sourceRegions[1]"
      :bounded="Boolean(tokenRows)"
      :has-normalization-analysis="hasNormalizationAnalysis(comparison.secondSubmissionId)"
      class="col-start-1 row-start-3 flex overflow-hidden md:row-start-2 print:col-start-2"
      :class="showTokenPanel ? 'md:col-start-3' : 'md:col-start-2'"
      @match-selected="(match) => showMatch(match, 'second')"
      @files-moved="filesMoved()"
      @open-normalization="
        (event) => openNormalizationInspector(comparison.secondSubmissionId, event)
      "
    />
    <MatchTokenPanel
      v-if="tokenRows && activeMatch"
      v-show="!inspectedSubmission"
      :key="comparison.allMatches.indexOf(activeMatch)"
      ref="tokenPanel"
      :match="activeMatch"
      :rows="tokenRows"
      :names="[
        reportStore().getDisplayName(comparison.firstSubmissionId),
        reportStore().getDisplayName(comparison.secondSubmissionId)
      ]"
      class="col-start-1 row-start-4 md:col-start-2 md:row-start-2"
      @preview="(regions) => (sourceRegions = regions)"
      @reveal="revealTokenSources"
      @close="closeTokenPanel"
    />
  </div>
</template>

<script setup lang="ts">
import { FontAwesomeIcon } from '@fortawesome/vue-fontawesome'
import { faPrint } from '@fortawesome/free-solid-svg-icons'
import {
  onMounted,
  ref,
  shallowRef,
  watch,
  type Ref,
  computed,
  onErrorCaptured,
  nextTick
} from 'vue'
import hljsLightMode from 'highlight.js/styles/vs.css?raw'
import hljsDarkMode from 'highlight.js/styles/vs2015.css?raw'
import { redirectOnError } from '@/router'
import {
  ContainerComponent,
  ButtonComponent,
  TextInformation,
  ToolTipComponent
} from '@jplag/ui-components/base'
import {
  MatchList,
  FilesContainer,
  OptionsSelectorComponent,
  MetricIcon,
  FileSortingOptions,
  fileSortingTooltips,
  MetricTypes
} from '@jplag/ui-components/widget'
import { reportStore } from '@/stores/reportStore'
import { Match, MetricJsonIdentifier, type NormalizationRegion } from '@jplag/model'
import { uiStore } from '@/stores/uiStore'
import BackButton from '@/components/BackButton.vue'
import NormalizationInspector from '@/components/NormalizationInspector.vue'
import MatchTokenPanel from '@/components/MatchTokenPanel.vue'
import { getMatchTokenRows } from '@/components/matchTokenRows'
import { getMatchSourceRegions } from '@/components/matchSourceRegions'

const props = defineProps({
  firstSubmissionId: {
    type: String,
    required: true
  },
  secondSubmissionId: {
    type: String,
    required: true
  }
})

const comparison = computed(() =>
  reportStore().getComparison(props.firstSubmissionId, props.secondSubmissionId)
)
const normalizationAnalysis = computed(() => reportStore().getNormalizationAnalysis())
const inspectedSubmissionId = ref<string | null>(null)
const closeInspectorButton = ref<HTMLButtonElement>()
let inspectorTrigger: HTMLElement | undefined
const firstTokens = computed(() =>
  reportStore().getComparisonTokens(comparison.value.firstSubmissionId)
)
const secondTokens = computed(() =>
  reportStore().getComparisonTokens(comparison.value.secondSubmissionId)
)
const projectedSourceMatches = computed(() => {
  const matches = comparison.value.allMatches
  if (!matches.some((match) => match.tiles?.length)) return undefined

  const first = firstTokens.value
  const second = secondTokens.value
  return first && second ? getMatchSourceRegions(matches, first, second) : undefined
})
const activeMatch = shallowRef<Match>()
const sourceRegions = ref<[first?: NormalizationRegion, second?: NormalizationRegion]>([])
const tokenRows = computed(() => {
  const match = activeMatch.value
  if (!match?.tiles?.length) return undefined

  const first = firstTokens.value
  const second = secondTokens.value
  return first && second ? getMatchTokenRows(match, first, second) : undefined
})
const showTokenPanel = computed(() => !inspectedSubmissionId.value && tokenRows.value !== undefined)
const inspectedSubmission = computed(() =>
  inspectedSubmissionId.value
    ? reportStore().getNormalizationSubmission(inspectedSubmissionId.value)
    : undefined
)
watch(
  () => [props.firstSubmissionId, props.secondSubmissionId],
  () => {
    inspectedSubmissionId.value = null
    inspectorTrigger = undefined
    activeMatch.value = undefined
    sourceRegions.value = []
  }
)

function hasNormalizationAnalysis(submissionId: string) {
  return normalizationAnalysis.value?.submissions[submissionId] !== undefined
}

async function openNormalizationInspector(submissionId: string, event: MouseEvent) {
  if (!(event.currentTarget instanceof HTMLElement)) return

  inspectorTrigger = event.currentTarget
  inspectedSubmissionId.value = submissionId
  await nextTick()
  closeInspectorButton.value?.focus()
}

async function closeNormalizationInspector() {
  inspectedSubmissionId.value = null
  const trigger = inspectorTrigger
  inspectorTrigger = undefined
  await nextTick()
  trigger?.focus()
}

const firstBaseCodeMatches = computed(() =>
  reportStore().getBaseCodeReport(props.firstSubmissionId)
)
const secondBaseCodeMatches = computed(() =>
  reportStore().getBaseCodeReport(props.secondSubmissionId)
)

const panel1: Ref<typeof FilesContainer | null> = ref(null)
const panel2: Ref<typeof FilesContainer | null> = ref(null)
const matchList = ref<InstanceType<typeof MatchList>>()
const tokenPanel = ref<InstanceType<typeof MatchTokenPanel>>()

async function showMatch(match: Match, from?: 'first' | 'second', focusTokens = false) {
  if (activeMatch.value !== match) sourceRegions.value = []
  activeMatch.value = match
  await nextTick()

  if (from !== 'first') panel1.value?.scrollTo(match.firstFileName, match.startInFirst.line)
  if (from !== 'second') panel2.value?.scrollTo(match.secondFileName, match.startInSecond.line)
  if (focusTokens) tokenPanel.value?.focus()
}

function revealTokenSources(regions: typeof sourceRegions.value) {
  sourceRegions.value = regions
  const [first, second] = regions
  if (first) panel1.value?.scrollTo(first.file, first.startLine, true)
  if (second) panel2.value?.scrollTo(second.file, second.startLine, true)
}

async function closeTokenPanel() {
  const match = activeMatch.value
  activeMatch.value = undefined
  sourceRegions.value = []
  await nextTick()
  if (match) matchList.value?.focusMatch(match)
}

const sortingOptions = [
  FileSortingOptions.ALPHABETICAL,
  FileSortingOptions.MATCH_COVERAGE,
  FileSortingOptions.MATCH_COUNT,
  FileSortingOptions.MATCH_SIZE
]
const movedAfterSorting = ref(false)
const sortingOptionSelector: Ref<typeof OptionsSelectorComponent | null> = ref(null)

function changeFileSorting(index: number) {
  movedAfterSorting.value = false
  if (index < 0) {
    return
  }
  uiStore().fileSorting = sortingOptions[index]
  panel1.value?.sortFiles(uiStore().fileSorting)
  panel2.value?.sortFiles(uiStore().fileSorting)
}

function filesMoved() {
  movedAfterSorting.value = true
  if (sortingOptionSelector.value) {
    sortingOptionSelector.value.select(-2)
  }
}

function print() {
  window.print()
}

// This code is responsible for changing the theme of the highlighted code depending on light/dark mode
// Changing the used style itself is the desired solution (https://github.com/highlightjs/highlight.js/issues/2115)
const styleholder: Ref<Node | null> = ref(null)

onMounted(() => {
  onThemeUpdate(uiStore().useDarkMode)
})

const useDarkMode = computed(() => {
  return uiStore().useDarkMode
})

watch(useDarkMode, (newValue) => {
  onThemeUpdate(newValue)
})

function onThemeUpdate(useDarkMode: boolean) {
  if (styleholder.value == null) {
    console.warn('Could not find styleholder. Syntax highlighting will not work.')
    return
  }
  const styleHolderDiv = styleholder.value as Node
  while (styleHolderDiv.hasChildNodes()) {
    styleHolderDiv.firstChild?.remove()
  }
  const styleElement = document.createElement('style')
  styleElement.innerHTML = useDarkMode ? hljsDarkMode : hljsLightMode
  styleHolderDiv.appendChild(styleElement)
}

onErrorCaptured((error) => {
  redirectOnError(error, 'Error displaying comparison:\n', 'OverviewView', 'Back to overview')
  return false
})
</script>

<style>
@media print {
  @page {
    size: landscape;
  }
}
</style>
