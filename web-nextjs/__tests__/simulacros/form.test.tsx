import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import CreateSimulacroPage from '@/app/simulacros/new/page';
import EditSimulacroPage from '@/app/simulacros/[id]/edit/page';
import { auth } from '@/auth';

const mockPush = jest.fn();
const mockRedirect = jest.fn();

jest.mock('next/navigation', () => ({
  useRouter: () => ({ push: mockPush }),
  redirect: (...args: unknown[]) => mockRedirect(...args),
}));

jest.mock('next-auth/react', () => ({
  signOut: jest.fn(),
  useSession: () => ({ data: null, status: 'unauthenticated' }),
}));

jest.mock('@/auth', () => ({
  auth: jest.fn(),
}));

const mockAuth = auth as jest.Mock;

const MOCK_EXAM_TYPES = [
  { id: 1, code: 'BIR', name: 'Biólogo Interno Residente' },
  { id: 2, code: 'MIR', name: 'Médico Interno Residente' },
];

const MOCK_MIR_PAGE_1 = {
  items: [
    {
      id: 101,
      examTypeCode: 'MIR',
      text: '¿Cuál es el tratamiento de la hipertensión esencial?',
      category: 'Cardiología',
      tag: 'farmacos, hipertension',
      tags: ['farmacos', 'hipertension'],
    },
    {
      id: 102,
      examTypeCode: 'MIR',
      text: '¿Qué marcador biológico indica daño miocárdico precoz?',
      category: 'Cardiología',
      tag: 'enzimas',
      tags: ['enzimas'],
    },
  ],
  page: 1,
  size: 20,
  total: 25,
  totalPages: 2,
};

const MOCK_MIR_PAGE_2 = {
  items: [
    {
      id: 103,
      examTypeCode: 'MIR',
      text: '¿Cuál es la causa más frecuente de hipotiroidismo primario?',
      category: 'Endocrinología',
      tag: 'tiroides, hipertension',
      tags: ['tiroides', 'hipertension'],
    },
  ],
  page: 2,
  size: 20,
  total: 25,
  totalPages: 2,
};

const MOCK_MIR_METADATA = {
  categories: ['Cardiología', 'Endocrinología'],
  tags: ['enzimas', 'farmacos', 'hipertension', 'tiroides'],
  totalQuestions: 25,
};

const MOCK_EXISTING_SIMULACRO = {
  id: 5,
  title: 'Simulacro Existente MIR',
  description: 'Descripción del simulacro existente',
  examTypeId: 2,
  examTypeCode: 'MIR',
  questionCount: 1,
  questions: [
    {
      position: 1,
      questionId: 101,
      text: '¿Cuál es el tratamiento de la hipertensión esencial?',
      category: 'Cardiología',
      tag: 'farmacos',
      options: [],
    },
  ],
};

describe('Simulacro Forms (New & Edit — Paginated & Lazy Loaded)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    global.fetch = jest.fn();
  });

  describe('CreateSimulacroPage (/simulacros/new)', () => {
    it('redirects unauthenticated users to /login', async () => {
      mockAuth.mockResolvedValue(null);

      const Component = await CreateSimulacroPage();
      render(Component);

      expect(mockRedirect).toHaveBeenCalledWith('/login');
    });

    it('denies access to users with role USER', async () => {
      mockAuth.mockResolvedValue({
        user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-user' },
      });

      const Component = await CreateSimulacroPage();
      render(Component);

      expect(screen.getByRole('heading', { name: /acceso denegado/i })).toBeInTheDocument();
    });

    it('does NOT fetch /api/questions on initial SSR, loads paginated bank questions on bank selection, supports pagination and tag selection', async () => {
      const user = userEvent.setup();
      mockAuth.mockResolvedValue({
        user: { name: 'creator', role: 'CREATOR', roles: ['ROLE_CREATOR'], accessToken: 'token-creator' },
      });

      (global.fetch as jest.Mock).mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = String(input);
        if (url.endsWith('/api/exam-types')) {
          return { ok: true, status: 200, json: async () => MOCK_EXAM_TYPES };
        }
        if (url.includes('/api/questions/bank-metadata?examType=MIR')) {
          return { ok: true, status: 200, json: async () => MOCK_MIR_METADATA };
        }
        if (url.includes('/api/questions/page') && url.includes('examType=MIR') && url.includes('page=2')) {
          return { ok: true, status: 200, json: async () => MOCK_MIR_PAGE_2 };
        }
        if (url.includes('/api/questions/page') && url.includes('examType=MIR')) {
          return { ok: true, status: 200, json: async () => MOCK_MIR_PAGE_1 };
        }
        if (url.includes('/api/questions/ids') && url.includes('examType=MIR') && url.includes('tag=hipertension')) {
          return { ok: true, status: 200, json: async () => [101, 103] };
        }
        if (url.endsWith('/api/mock-exams') && init?.method === 'POST') {
          return { ok: true, status: 201, json: async () => ({ id: 50, title: 'Nuevo Simulacro MIR' }) };
        }
        throw new Error(`Unexpected fetch URL in test: ${url}`);
      });

      const Component = await CreateSimulacroPage();
      render(Component);

      // SSR must ONLY have called /api/exam-types, NEVER full /api/questions
      const initialCalls = (global.fetch as jest.Mock).mock.calls.map((c) => String(c[0]));
      expect(initialCalls).toHaveLength(1);
      expect(initialCalls[0]).toContain('/api/exam-types');

      expect(screen.getByRole('heading', { level: 1, name: /nuevo simulacro/i })).toBeInTheDocument();

      await user.type(screen.getByLabelText(/título/i), 'Nuevo Simulacro MIR');
      await user.type(screen.getByLabelText(/descripción/i), 'Preparación para el examen');

      // Select MIR bank -> triggers paginated page 1 + metadata load
      await user.selectOptions(screen.getByLabelText(/banco de preguntas/i), '2');

      expect(await screen.findByText('¿Cuál es el tratamiento de la hipertensión esencial?')).toBeInTheDocument();
      expect(screen.getAllByText('#farmacos').length).toBeGreaterThanOrEqual(1);
      expect(screen.getAllByText('#hipertension').length).toBeGreaterThanOrEqual(1);
      expect(screen.getByText(/página\s*1\s*de\s*2/i)).toBeInTheDocument();

      // Navigate to Page 2
      await user.click(screen.getByRole('button', { name: /siguiente/i }));
      expect(await screen.findByText('¿Cuál es la causa más frecuente de hipotiroidismo primario?')).toBeInTheDocument();
      expect(screen.getByText(/página\s*2\s*de\s*2/i)).toBeInTheDocument();

      // Add all questions of tag 'hipertension' across all pages (101 & 103)
      const tagSelect = screen.getByLabelText(/añadir por tag/i);
      await user.selectOptions(tagSelect, 'hipertension');
      await user.click(screen.getByRole('button', { name: /añadir todas del tag/i }));

      await waitFor(() => {
        expect(screen.getByText(/seleccionadas:\s*2/i)).toBeInTheDocument();
      });

      await user.click(screen.getByRole('button', { name: /crear simulacro/i }));

      await waitFor(() => {
        expect(global.fetch).toHaveBeenCalledWith(
          expect.stringContaining('/api/mock-exams'),
          expect.objectContaining({
            method: 'POST',
            body: JSON.stringify({
              title: 'Nuevo Simulacro MIR',
              description: 'Preparación para el examen',
              examTypeId: 2,
              questionIds: [101, 103],
            }),
          })
        );
        expect(mockPush).toHaveBeenCalledWith('/simulacros/50');
      });
    });
  });

  describe('EditSimulacroPage (/simulacros/[id]/edit)', () => {
    it('loads existing mock exam with paginated first page (never full /api/questions) and updates it', async () => {
      const user = userEvent.setup();
      mockAuth.mockResolvedValue({
        user: { name: 'admin', role: 'ADMIN', roles: ['ROLE_ADMIN'], accessToken: 'token-admin' },
      });

      (global.fetch as jest.Mock).mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = String(input);
        if (url.endsWith('/api/mock-exams/5') && (!init?.method || init.method === 'GET')) {
          return { ok: true, status: 200, json: async () => MOCK_EXISTING_SIMULACRO };
        }
        if (url.endsWith('/api/exam-types')) {
          return { ok: true, status: 200, json: async () => MOCK_EXAM_TYPES };
        }
        if (url.includes('/api/questions/bank-metadata?examType=MIR')) {
          return { ok: true, status: 200, json: async () => MOCK_MIR_METADATA };
        }
        if (url.includes('/api/questions/page') && url.includes('examType=MIR')) {
          return { ok: true, status: 200, json: async () => MOCK_MIR_PAGE_1 };
        }
        if (url.endsWith('/api/mock-exams/5') && init?.method === 'PUT') {
          return { ok: true, status: 200, json: async () => ({ id: 5, title: 'Simulacro Existente MIR' }) };
        }
        throw new Error(`Unexpected fetch URL in edit test: ${url}`);
      });

      const Component = await EditSimulacroPage({ params: Promise.resolve({ id: '5' }) });
      render(Component);

      // Verify full /api/questions was NEVER called
      const ssrCalls = (global.fetch as jest.Mock).mock.calls.map((c) => String(c[0]));
      expect(ssrCalls).not.toContainEqual(expect.stringMatching(/\/api\/questions$/));

      expect(screen.getByRole('heading', { level: 1, name: /editar simulacro/i })).toBeInTheDocument();
      expect(screen.getByLabelText(/título/i)).toHaveValue('Simulacro Existente MIR');
      expect(screen.getByText(/seleccionadas:\s*1/i)).toBeInTheDocument();

      const q2Checkbox = await screen.findByRole('checkbox', {
        name: /¿qué marcador biológico indica daño miocárdico precoz\?/i,
      });
      await user.click(q2Checkbox);
      expect(screen.getByText(/seleccionadas:\s*2/i)).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: /guardar cambios/i }));

      await waitFor(() => {
        expect(global.fetch).toHaveBeenCalledWith(
          expect.stringContaining('/api/mock-exams/5'),
          expect.objectContaining({
            method: 'PUT',
            body: JSON.stringify({
              title: 'Simulacro Existente MIR',
              description: 'Descripción del simulacro existente',
              examTypeId: 2,
              questionIds: [101, 102],
            }),
          })
        );
        expect(mockPush).toHaveBeenCalledWith('/simulacros/5');
      });
    });
  });
});
