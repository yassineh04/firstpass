/** One bar of a BarChart: `value` sets its length and `text` is the value as the reader reads it. */
export interface Bar<K extends string = string> {
  key: K
  label: string
  value: number
  text: string
}
