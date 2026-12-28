export function Loading({ what = 'recipes' }: { what?: string }) {
  return (
    <p className="status" role="status">
      Loading {what}…
    </p>
  )
}

export function ErrorMessage({ what = 'recipes', onRetry }: { what?: string; onRetry?: () => void }) {
  return (
    <div className="status status-error" role="alert">
      <p>Could not load {what}. Is the backend running?</p>
      {onRetry && (
        <button type="button" onClick={onRetry}>
          Try again
        </button>
      )}
    </div>
  )
}
