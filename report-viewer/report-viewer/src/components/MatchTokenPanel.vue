<template>
  <ContainerComponent
    role="region"
    :aria-labelledby="headingId"
    class="flex min-h-0 min-w-0 flex-col print:hidden"
    @keydown.esc.stop="$emit('close')"
  >
    <div class="mb-1 flex items-center justify-between gap-2">
      <h3 :id="headingId" class="flex items-center gap-2 font-bold">
        <span class="size-3 rounded-sm" :style="{ background: matchColor }"></span>
        Match tokens
      </h3>
      <button
        type="button"
        aria-label="Close match tokens"
        class="cursor-pointer rounded px-2 text-lg leading-tight hover:bg-gray-200 dark:hover:bg-gray-700"
        @click="$emit('close')"
      >
        ×
      </button>
    </div>

    <div ref="track" class="max-h-24 min-h-0 scroll-pt-6 overflow-auto md:max-h-none md:grow">
      <table
        role="grid"
        :aria-labelledby="headingId"
        :aria-describedby="instructionsId"
        class="w-full table-fixed border-separate border-spacing-x-1 border-spacing-y-0.5"
      >
        <thead class="bg-container-light dark:bg-container-dark sticky top-0 z-10">
          <tr>
            <th
              v-for="name in names"
              :key="name"
              scope="col"
              class="truncate px-1 pb-1 text-left text-xs font-semibold"
              :title="name"
            >
              {{ name }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(pair, index) in rows" :key="index">
            <td v-for="side in [0, 1]" :key="side" class="p-0">
              <button
                v-if="pair[side]"
                type="button"
                :data-row="index"
                :data-side="side"
                :tabindex="tabStop.row === index && tabStop.side === side ? 0 : -1"
                :aria-label="tokenLabel(pair[side], Boolean(pair[1 - side]))"
                :aria-pressed="selected === index"
                :title="`${pair[side].type} · ${tokenLocation(pair[side])}`"
                :style="{ background: pair[1 - side] ? matchColor : undefined }"
                class="block w-full cursor-pointer rounded-sm border border-transparent px-1 py-0.5 text-left font-mono text-xs break-all focus-visible:outline-2 focus-visible:-outline-offset-2"
                :class="[
                  pair[1 - side] ? '' : 'border-dashed! border-gray-400!',
                  active === index ? 'ring-2 ring-blue-600 ring-inset dark:ring-sky-300' : ''
                ]"
                @pointerenter="hovered = index"
                @pointerleave="hovered = undefined"
                @focus="focusToken(index, side)"
                @blur="focused = undefined"
                @click="select(index, side)"
                @keydown="navigate($event, index, side)"
              >
                {{ pair[side].type }}
              </button>
              <span
                v-else
                aria-hidden="true"
                class="mx-1 block border-t border-dashed border-gray-300 dark:border-gray-600"
              ></span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <div class="mt-2 text-xs text-gray-600 dark:text-gray-300">
      <p :id="instructionsId">
        {{ hasGaps ? 'Dashed tokens are outside exact matches. ' : '' }}Use arrow keys to inspect
        tokens.
      </p>
      <div class="mt-0.5 grid grid-cols-2 gap-1 px-1" aria-hidden="true">
        <p
          v-for="(token, side) in activePair"
          :key="side"
          class="truncate"
          :title="token ? tokenLocation(token) : undefined"
        >
          {{
            token?.region
              ? `Line ${token.region.startLine}`
              : token
                ? 'Source unavailable'
                : '\u00a0'
          }}
        </p>
      </div>
    </div>
  </ContainerComponent>
</template>

<script setup lang="ts">
import { computed, ref, useId, watch } from 'vue'
import type { ComparisonToken, Match, NormalizationRegion } from '@jplag/model'
import { ContainerComponent } from '@jplag/ui-components/base'
import { getMatchColor } from '@jplag/ui-components/widget/fileDisplaying/MatchColors'
import type { MatchTokenRow } from './matchTokenRows'

type SourcePair = [first?: NormalizationRegion, second?: NormalizationRegion]

const props = defineProps<{
  match: Match
  names: [string, string]
  rows: MatchTokenRow[]
}>()

const emit = defineEmits<{
  close: []
  preview: [regions: SourcePair]
  reveal: [regions: SourcePair]
}>()

const headingId = useId()
const instructionsId = useId()
const track = ref<HTMLElement>()
const cursor = ref<{ row: number; side: number }>()
const tabStop = computed(() => cursor.value ?? { row: 0, side: props.rows[0][0] ? 0 : 1 })
const hovered = ref<number>()
const focused = ref<number>()
const selected = ref<number>()
const active = computed(() => hovered.value ?? focused.value ?? selected.value)
const matchColor = computed(() => getMatchColor(0.3, props.match.colorIndex))

const hasGaps = computed(() => props.rows.some(([first, second]) => !first || !second))
const activePair = computed(() => {
  const pair = active.value === undefined ? undefined : props.rows[active.value]
  return [pair?.[0], pair?.[1]]
})

function regionsAt(index: number | undefined): SourcePair {
  const pair = index === undefined ? undefined : props.rows[index]
  return [pair?.[0]?.region ?? undefined, pair?.[1]?.region ?? undefined]
}

watch(active, (index) => emit('preview', regionsAt(index)))

function focusToken(row: number, side: number) {
  cursor.value = { row, side }
  focused.value = row
}

function select(row: number, side: number) {
  cursor.value = { row, side }
  selected.value = row
  emit('reveal', regionsAt(row))
}

function navigate(event: KeyboardEvent, row: number, side: number) {
  if (event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey)
    return

  let nextRow = row
  let nextSide = side
  if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
    const direction = event.key === 'ArrowUp' ? -1 : 1
    do {
      nextRow += direction
    } while (props.rows[nextRow] && !props.rows[nextRow][side])
  } else if (event.key === (side === 0 ? 'ArrowRight' : 'ArrowLeft')) {
    nextSide = 1 - side
  } else {
    return
  }

  const next = track.value?.querySelector<HTMLButtonElement>(
    `button[data-row="${nextRow}"][data-side="${nextSide}"]`
  )
  if (!next) return

  event.preventDefault()
  hovered.value = undefined
  next.focus({ preventScroll: true })
  next.scrollIntoView({ block: 'nearest', inline: 'nearest' })
  select(nextRow, nextSide)
}

function tokenLabel(token: ComparisonToken, paired: boolean) {
  return `${token.type}, token ${token.index}, ${paired ? 'exact match' : 'unpaired'}, ${tokenLocation(token)}`
}

function tokenLocation(token: ComparisonToken) {
  const region = token.region
  return region
    ? `${region.file.split('/').at(-1)}, line ${region.startLine}`
    : 'Source location unavailable'
}
defineExpose({
  focus: () => track.value?.querySelector<HTMLButtonElement>('button[tabindex="0"]')?.focus()
})
</script>
