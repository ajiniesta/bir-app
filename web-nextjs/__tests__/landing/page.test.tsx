import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import React from 'react';
import LandingPage from '@/app/page';
import { auth } from '@/auth';

const mockPush = jest.fn();
const mockRefresh = jest.fn();
const mockRedirect = jest.fn();
jest.mock('next/navigation', () => ({
  useRouter: () => ({
    push: mockPush,
    refresh: mockRefresh,
  }),
  redirect: (...args: unknown[]) => mockRedirect(...args),
}));

const linkCalls: Array<{ href: unknown; prefetch?: unknown }> = [];
jest.mock('next/link', () => {
  return function MockLink({
    href,
    prefetch,
    children,
    ...rest
  }: {
    href: string;
    prefetch?: boolean | null;
    children: React.ReactNode;
    [key: string]: unknown;
  }) {
    linkCalls.push({ href, prefetch });
    return (
      <a href={href} {...rest}>
        {children}
      </a>
    );
  };
});

const mockSignOut = jest.fn();
jest.mock('next-auth/react', () => ({
  signOut: (...args: unknown[]) => mockSignOut(...args),
  useSession: () => ({ data: null, status: 'unauthenticated' }),
}));

jest.mock('@/auth', () => ({
  auth: jest.fn(),
}));

const mockAuth = auth as jest.Mock;

describe('LandingPage (/)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    linkCalls.length = 0;
    global.fetch = jest.fn();
  });

  it('renders the main heading BirApp and residency exam description for anonymous users without API calls', async () => {
    mockAuth.mockResolvedValue(null);

    const Component = await LandingPage();
    render(Component);

    const heading = screen.getByRole('heading', { name: /BirApp/i, level: 1 });
    expect(heading).toBeInTheDocument();

    const description = screen.getByText(
      /Banco de preguntas tipo test para las oposiciones MIR, EIR, BIR, FIR, PIR, QIR y RFIR/i
    );
    expect(description).toBeInTheDocument();
    expect(global.fetch).not.toHaveBeenCalled();
  });

  it('renders CTA buttons for unauthenticated visitors (register and login) and no logout button', async () => {
    mockAuth.mockResolvedValue(null);

    const Component = await LandingPage();
    render(Component);

    const registerBtn = screen.getByRole('link', { name: /crear una cuenta/i });
    expect(registerBtn).toBeInTheDocument();
    expect(registerBtn).toHaveAttribute('href', '/register');

    const loginBtns = screen.getAllByRole('link', { name: /iniciar sesión/i });
    expect(loginBtns.length).toBeGreaterThanOrEqual(1);
    expect(loginBtns.some((btn) => btn.getAttribute('href') === '/login')).toBe(true);

    expect(screen.queryByRole('button', { name: /cerrar sesión/i })).not.toBeInTheDocument();
    expect(global.fetch).not.toHaveBeenCalled();
  });

  it('renders static platform tools and all 7 FSE specialties for anonymous visitors without dynamic counters', async () => {
    mockAuth.mockResolvedValue(null);

    const Component = await LandingPage();
    render(Component);

    expect(
      screen.getByRole('heading', { name: /herramientas de estudio/i })
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: /^modo libre$/i })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: /^modo repaso$/i })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: /^simulacros$/i })).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: /dudas y estadísticas/i })
    ).toBeInTheDocument();

    expect(
      screen.getByRole('heading', { name: /especialidades disponibles/i })
    ).toBeInTheDocument();
    for (const code of ['MIR', 'EIR', 'BIR', 'FIR', 'PIR', 'QIR', 'RFIR']) {
      expect(screen.getByText(code)).toBeInTheDocument();
    }
    expect(screen.getByText('Biología y Bioquímica')).toBeInTheDocument();
    expect(screen.getByText('Radiofísica Hospitalaria')).toBeInTheDocument();

    expect(screen.queryByText(/preguntas ·/i)).not.toBeInTheDocument();
    expect(global.fetch).not.toHaveBeenCalled();
  });

  it('renders quick actions and static platform info for authenticated users with ZERO backend fetch calls', async () => {
    mockAuth.mockResolvedValue({
      user: {
        name: 'alumno1',
        role: 'USER',
        accessToken: 'jwt-token-alumno1',
      },
    });

    const Component = await LandingPage();
    render(Component);

    // Must NOT call /api/stats/banks or any other backend endpoint
    expect(global.fetch).not.toHaveBeenCalled();

    // Quick action buttons preserved
    expect(
      screen.getByRole('link', { name: /empezar modo libre/i })
    ).toHaveAttribute('href', '/free');
    expect(
      screen.getAllByRole('link', { name: /^modo repaso$/i }).some((l) => l.getAttribute('href') === '/repaso')
    ).toBe(true);
    expect(
      screen.getAllByRole('link', { name: /^mis dudas$/i }).some((l) => l.getAttribute('href') === '/dudas')
    ).toBe(true);
    expect(
      screen.getByRole('link', { name: /ver simulacros/i })
    ).toHaveAttribute('href', '/simulacros');
    expect(
      screen.getAllByRole('link', { name: /^mis estadísticas$/i }).some((l) => l.getAttribute('href') === '/estadisticas')
    ).toBe(true);

    // Static platform info rendered instead of dynamic DB bank stats
    expect(
      screen.getByRole('heading', { name: /herramientas de estudio/i })
    ).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: /especialidades disponibles/i })
    ).toBeInTheDocument();
    expect(
      screen.queryByText(/No tienes bancos de preguntas asignados/i)
    ).not.toBeInTheDocument();
    expect(screen.queryByText(/preguntas ·/i)).not.toBeInTheDocument();
  });

  it('disables eager prefetching (prefetch={false}) on authenticated dynamic routes linked from the dashboard and navbar', async () => {
    mockAuth.mockResolvedValue({
      user: {
        name: 'admin',
        role: 'ADMIN',
        accessToken: 'jwt-token-admin',
      },
    });

    const Component = await LandingPage();
    render(Component);

    const dynamicHrefs = [
      '/free',
      '/repaso',
      '/dudas',
      '/simulacros',
      '/estadisticas',
      '/questions',
      '/revisiones',
      '/admin/users',
      '/profile',
    ];

    for (const href of dynamicHrefs) {
      const matchingLinks = linkCalls.filter((call) => call.href === href);
      expect(matchingLinks.length).toBeGreaterThan(0);
      for (const link of matchingLinks) {
        expect(link.prefetch).toBe(false);
      }
    }
  });

  it('renders Logout option on the Landing Page when user is logged in and logs out on click', async () => {
    const user = userEvent.setup();
    mockSignOut.mockResolvedValueOnce(undefined);
    mockAuth.mockResolvedValue({
      user: {
        name: 'alumno1',
        role: 'USER',
        accessToken: 'jwt-token-alumno1',
      },
    });

    const Component = await LandingPage();
    render(Component);

    expect(global.fetch).not.toHaveBeenCalled();

    const logoutBtn = screen.getByRole('button', { name: /cerrar sesión/i });
    expect(logoutBtn).toBeInTheDocument();

    await user.click(logoutBtn);

    await waitFor(() => {
      expect(mockSignOut).toHaveBeenCalledWith({ redirect: false });
      expect(mockPush).toHaveBeenCalledWith('/');
    });
  });
});
