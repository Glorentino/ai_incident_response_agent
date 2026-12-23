import { NavLink, Outlet } from "react-router";

export default function Layout() {
    return (
        <div className="layout">
            <nav className="sidebar">
                <h1>Incident Response</h1>
                <NavLink to="/" end>Overview</NavLink>
                <NavLink to="/incidents" end>Incidents</NavLink>
                <NavLink to="/incidents/new" end>New incident</NavLink>
            </nav>
            <main className="content">
                <Outlet />
            </main>
        </div>
    )
}