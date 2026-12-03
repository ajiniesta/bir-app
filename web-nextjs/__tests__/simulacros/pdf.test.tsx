import { render, screen } from '@testing-library/react';
import SimulacroPdfPage from '@/app/simulacros/[id]/pdf/page';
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

const MOCK_EXAM_FOR_PDF = {
  id: 1,
  title: 'Simulacro MIR 2026 - Convocatoria Enero',
  description: 'Instrucciones: use bolígrafo azul o negro.',
  examTypeCode: 'MIR',
  examTypeName: 'Médico Interno Residente',
  questionCount: 2,
  questions: [
    {
      position: 1,
      questionId: 101,
      text: '¿Cuál es el agente causal de la neumonía típica adquirida en la comunidad?',
      category: 'Neumología',
      tag: 'infecciosas',
      explanation: 'Streptococcus pneumoniae es el patógeno bacteriano predominante.',
      options: [
        { letter: 'A', text: 'Streptococcus pneumoniae' },
        { letter: 'B', text: 'Mycoplasma pneumoniae' },
      ],
    },
    {
      position: 2,
      questionId: 102,
      text: '¿Qué prueba diagnóstica es el gold standard para el reflujo gastroesofágico?',
      category: 'Digestivo',
      tag: 'diagnostico',
      explanation: 'La pH-metría de 24 horas es la prueba estándar.',
      options: [
        { letter: 'A', text: 'Endoscopia digestiva alta' },
        { letter: 'B', text: 'pH-metría de 24 horas' },
      ],
    },
  ],
};

describe('SimulacroPdfPage (/simulacros/[id]/pdf)', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    global.fetch = jest.fn();
  });

  it('redirects unauthenticated users to /login', async () => {
    mockAuth.mockResolvedValue(null);

    const Component = await SimulacroPdfPage({
      params: Promise.resolve({ id: '1' }),
    });
    render(Component);

    expect(mockRedirect).toHaveBeenCalledWith('/login');
  });

  it('renders printable exam with questions and answer sheet without correct answers', async () => {
    mockAuth.mockResolvedValue({
      user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-1' },
    });

    (global.fetch as jest.Mock).mockResolvedValueOnce({
      ok: true,
      json: async () => MOCK_EXAM_FOR_PDF,
    });

    const Component = await SimulacroPdfPage({
      params: Promise.resolve({ id: '1' }),
    });
    render(Component);

    // Title and metadata
    expect(screen.getByRole('heading', { level: 1, name: 'Simulacro MIR 2026 - Convocatoria Enero' })).toBeInTheDocument();
    expect(screen.getByText(/médico interno residente \(mir\)/i)).toBeInTheDocument();
    expect(screen.getByText('Instrucciones: use bolígrafo azul o negro.')).toBeInTheDocument();

    // Questions and options
    expect(screen.getByText('¿Cuál es el agente causal de la neumonía típica adquirida en la comunidad?')).toBeInTheDocument();
    expect(screen.getByText('Streptococcus pneumoniae')).toBeInTheDocument();
    expect(screen.getByText('Mycoplasma pneumoniae')).toBeInTheDocument();

    expect(screen.getByText('¿Qué prueba diagnóstica es el gold standard para el reflujo gastroesofágico?')).toBeInTheDocument();
    expect(screen.getByText('Endoscopia digestiva alta')).toBeInTheDocument();
    expect(screen.getByText('pH-metría de 24 horas')).toBeInTheDocument();

    // Must NOT reveal correct answers
    expect(screen.queryByText(/^correcta$/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/respuesta correcta/i)).not.toBeInTheDocument();

    // Answer sheet
    expect(screen.getByRole('heading', { level: 2, name: /hoja de respuestas/i })).toBeInTheDocument();
    expect(screen.getByTestId('omr-svg-template')).toBeInTheDocument();
    expect(screen.getByTestId('omr-fiducial-tl')).toBeInTheDocument();
    expect(screen.getByTestId('omr-fiducial-tr')).toBeInTheDocument();
    expect(screen.getByTestId('omr-fiducial-br')).toBeInTheDocument();
    expect(screen.getByTestId('omr-fiducial-bl')).toBeInTheDocument();
    // Only renders rows 1..2 for a 2-question exam, never 3..210
    expect(screen.getByTestId('omr-row-1')).toBeInTheDocument();
    expect(screen.getByTestId('omr-row-2')).toBeInTheDocument();
    expect(screen.queryByTestId('omr-row-3')).not.toBeInTheDocument();
  });

  it('fits all 210 questions inside the single-page OMR SVG answer sheet when exam has 210 questions', async () => {
    mockAuth.mockResolvedValue({
      user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-1' },
    });

    const exam210 = {
      ...MOCK_EXAM_FOR_PDF,
      questionCount: 210,
      questions: Array.from({ length: 210 }, (_, idx) => ({
        position: idx + 1,
        questionId: 1000 + idx,
        text: `Enunciado pregunta ${idx + 1}`,
        category: 'General',
        tag: null,
        explanation: null,
        options: [
          { letter: 'A', text: 'Opción A' },
          { letter: 'B', text: 'Opción B' },
          { letter: 'C', text: 'Opción C' },
          { letter: 'D', text: 'Opción D' },
        ],
      })),
    };

    (global.fetch as jest.Mock).mockResolvedValueOnce({
      ok: true,
      json: async () => exam210,
    });

    const Component = await SimulacroPdfPage({
      params: Promise.resolve({ id: '1' }),
    });
    render(Component);

    const svg = screen.getByTestId('omr-svg-template');
    expect(svg).toBeInTheDocument();
    expect(screen.getByTestId('omr-row-1')).toBeInTheDocument();
    expect(screen.getByTestId('omr-row-200')).toBeInTheDocument();
    expect(screen.getByTestId('omr-row-210')).toBeInTheDocument();
    // Single answer-sheet section
    expect(screen.getAllByTestId('omr-answer-sheet')).toHaveLength(1);
  });
});
