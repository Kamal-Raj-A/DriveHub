import type { ComponentProps } from 'react'
import { cva } from 'class-variance-authority'
import { cn } from '@/lib/utils'

const buttonStyles = cva(
  'inline-flex items-center justify-center gap-2 rounded-lg px-4 py-2 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-4 disabled:opacity-50',
  { variants: { variant: { primary: 'bg-primary text-primary-foreground hover:brightness-110', outline: 'border border-border hover:bg-muted' } }, defaultVariants: { variant: 'primary' } },
)

export function Button({ className, variant, ...props }: ComponentProps<'button'> & { variant?: 'primary' | 'outline' }) {
  return <button type="button" className={cn(buttonStyles({ variant }), className)} {...props} />
}
