<!--
  Base Component to separate content into multiple chunks
-->
<template>
  <component
    :is="as"
    class="border-container-border-light bg-container-light dark:border-container-border-dark dark:bg-container-dark box-border rounded-md border p-2 shadow-sm print:border-2 print:shadow-none"
  >
    <slot></slot>
  </component>
</template>

<script setup lang="ts">
withDefaults(defineProps<{ as?: 'div' | 'button' }>(), { as: 'div' })
</script>
