import { Link } from 'react-router-dom'

export function NotFoundPage() {
  return (
    <div className="status">
      <h1>Page not found</h1>
      <p>
        <Link to="/">Go home</Link>
      </p>
    </div>
  )
}
