import { useId, type ReactNode } from 'react'
import type { ApiProblem } from '../lib/problem'
import { Rejection } from './Rejection'

type Variant = 'primary' | 'danger' | 'plain'

const variantClass: Record<Variant, string> = { primary: 'btn btn-primary', danger: 'btn btn-danger', plain: 'btn' }

/**
 * 1 回押す操作のボタン。実行中は押せず、押せない理由があれば横に出し、拒まれたら下に理由を出す。
 * 理由は aria-describedby でボタンに結びつける。
 */
export function ActionButton({
  label,
  onRun,
  pending,
  disabledReason,
  variant = 'plain',
  small = false,
  type = 'button',
}: {
  label: ReactNode
  onRun?: () => void
  pending: boolean
  disabledReason?: string | null
  variant?: Variant
  small?: boolean
  type?: 'button' | 'submit'
}) {
  const reasonId = useId()
  return (
    <span className="row row-inline">
      <button
        type={type}
        className={`${variantClass[variant]}${small ? ' btn-small' : ''}`}
        disabled={pending || Boolean(disabledReason)}
        aria-busy={pending}
        aria-describedby={disabledReason ? reasonId : undefined}
        onClick={onRun}
      >
        {pending && <span className="spinner" aria-hidden />}
        {label}
      </button>
      {disabledReason && (
        <span id={reasonId} className="reason">
          {disabledReason}
        </span>
      )}
    </span>
  )
}

/** ボタンと、その操作が拒まれた理由をまとめたもの。 */
export function Action(props: Parameters<typeof ActionButton>[0] & { error: ApiProblem | null }) {
  const { error, ...button } = props
  return (
    <div className="stack stack-start">
      <div className="row">
        <ActionButton {...button} />
      </div>
      <Rejection error={error} />
    </div>
  )
}
