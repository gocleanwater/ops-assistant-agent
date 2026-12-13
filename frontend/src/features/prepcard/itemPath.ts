import { prepCardPath } from '@/app/paths'
import { ITEM_PARAM } from './text'

export function itemPath(packageId: string, updateId: string, itemId: string): string {
  return `${prepCardPath(packageId, updateId)}?${new URLSearchParams({ [ITEM_PARAM]: itemId }).toString()}`
}
