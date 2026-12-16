import { Link, NavLink, Outlet, useNavigate } from 'react-router';
import { useAuth } from './auth';
import { BikeMark } from './BikeMark';
import { canManageFleet, canManageService, isTechnician } from './roles';

/** Header with the log out button, shown on the pages that need login. */
export function Layout() {
  const { logOut, roles } = useAuth();
  const navigate = useNavigate();

  function handleLogOut() {
    logOut();
    navigate('/login', { replace: true });
  }

  return (
    <>
      <header className="app-header">
        <Link to="/hubs" className="app-title">
          <BikeMark />
          PedalPoint
        </Link>
        <nav aria-label="Main" className="app-nav">
          <NavLink to="/hubs" id="nav-hubs">
            Hubs
          </NavLink>
          <NavLink to="/activity" id="nav-activity">
            My activity
          </NavLink>
          {canManageFleet(roles) && (
            <NavLink to="/operator" id="nav-fleet">
              Fleet
            </NavLink>
          )}
          {isTechnician(roles) && (
            <NavLink to="/technician" id="nav-tickets">
              My tickets
            </NavLink>
          )}
          {canManageService(roles) && (
            <NavLink to="/backoffice" id="nav-backoffice">
              Backoffice
            </NavLink>
          )}
        </nav>
        <button type="button" id="logout-button" className="button-ghost" onClick={handleLogOut}>
          Log out
        </button>
      </header>
      <main>
        <Outlet />
      </main>
    </>
  );
}
