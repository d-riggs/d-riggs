import { Link, NavLink, Outlet } from 'react-router-dom'

export function Layout() {
  return (
    <>
      <header className="site-header">
        <div className="container header-inner">
          <Link to="/" className="brand">
            Recipes
          </Link>
          <nav aria-label="Main">
            <NavLink to="/" end>
              Home
            </NavLink>
            <NavLink to="/recipes">Browse</NavLink>
          </nav>
        </div>
      </header>
      <main className="container">
        <Outlet />
      </main>
      <footer className="site-footer">
        <div className="container">
          <p>
            A portfolio project. Recipe data and images from{' '}
            <a href="https://www.themealdb.com/" target="_blank" rel="noreferrer">
              TheMealDB
            </a>
            . Recipes marked “AI-generated demo” are examples only and have not been tested.
          </p>
        </div>
      </footer>
    </>
  )
}
