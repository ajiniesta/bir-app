import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import SimulacroAttemptPage from '@/app/simulacros/[id]/attempts/[attemptId]/page';
import { auth } from '@/auth';
import { rasterizeUploadedSheet } from '@/app/simulacros/omr/fileRasterizer';
import { scanOmrSheet } from '@/app/simulacros/omr/omrScanner';

jest.mock('@/app/simulacros/omr/fileRasterizer', () => ({
  rasterizeUploadedSheet: jest.fn(),
}));

jest.mock('@/app/simulacros/omr/omrScanner', () => ({
  scanOmrSheet: jest.fn(),
}));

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

const MOCK_IN_PROGRESS_ATTEMPT = {
  id: 25,
  mockExamId: 1,
  mockExamTitle: 'Simulacro MIR 2026',
  examTypeCode: 'MIR',
  examTypeName: 'Médico Interno Residente',
  startedAt: '2026-03-01T10:00:00Z',
  finishedAt: null,
  finished: false,
  totalQuestions: 2,
  answeredCount: 0,
  correctCount: 0,
  accuracy: 0.0,
  items: [
    {
      position: 1,
      questionId: 101,
      questionText: '¿Cuál es el antiarrítmico de elección en taquicardia supraventricular por reentrada nodal?',
      category: 'Cardiología',
      tag: 'farmacos',
      explanation: null,
      answered: false,
      selectedLetter: null,
      correct: null,
      correctLetter: null,
      options: [
        { letter: 'A', text: 'Adenosina intravenosa' },
        { letter: 'B', text: 'Digoxina' },
      ],
    },
    {
      position: 2,
      questionId: 102,
      questionText: '¿Qué célula produce surfactante pulmonar?',
      category: 'Neumología',
      tag: 'histologia',
      explanation: null,
      answered: false,
      selectedLetter: null,
      correct: null,
      correctLetter: null,
      options: [
        { letter: 'A', text: 'Neumocito tipo II' },
        { letter: 'B', text: 'Macrófago alveolar' },
      ],
    },
  ],
};

const MOCK_FINISHED_ATTEMPT = {
  ...MOCK_IN_PROGRESS_ATTEMPT,
  finished: true,
  finishedAt: '2026-03-01T11:00:00Z',
};

describe('SimulacroAttemptPage (/simulacros/[id]/attempts/[attemptId])', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    global.fetch = jest.fn();
    window.confirm = jest.fn(() => true);
  });

  it('redirects unauthenticated users to /login', async () => {
    mockAuth.mockResolvedValue(null);

    const Component = await SimulacroAttemptPage({
      params: Promise.resolve({ id: '1', attemptId: '25' }),
      searchParams: Promise.resolve({}),
    });
    render(Component);

    expect(mockRedirect).toHaveBeenCalledWith('/login');
  });

  it('redirects to result page if attempt is already finished', async () => {
    mockAuth.mockResolvedValue({
      user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-1' },
    });

    (global.fetch as jest.Mock).mockResolvedValueOnce({
      ok: true,
      json: async () => MOCK_FINISHED_ATTEMPT,
    });

    const Component = await SimulacroAttemptPage({
      params: Promise.resolve({ id: '1', attemptId: '25' }),
      searchParams: Promise.resolve({}),
    });
    render(Component);

    expect(mockRedirect).toHaveBeenCalledWith('/simulacros/1/attempts/25/result');
  });

  it('renders current question, radio options, and handles saving answer', async () => {
    const user = userEvent.setup();
    mockAuth.mockResolvedValue({
      user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-1' },
    });

    (global.fetch as jest.Mock)
      .mockResolvedValueOnce({
        ok: true,
        json: async () => MOCK_IN_PROGRESS_ATTEMPT,
      })
      .mockResolvedValueOnce({
        ok: true,
        json: async () => ({
          ...MOCK_IN_PROGRESS_ATTEMPT,
          answeredCount: 1,
          items: [
            {
              ...MOCK_IN_PROGRESS_ATTEMPT.items[0],
              answered: true,
              selectedLetter: 'A',
            },
            MOCK_IN_PROGRESS_ATTEMPT.items[1],
          ],
        }),
      });

    const Component = await SimulacroAttemptPage({
      params: Promise.resolve({ id: '1', attemptId: '25' }),
      searchParams: Promise.resolve({ position: '1' }),
    });
    render(Component);

    expect(screen.getByText('Pregunta 1 de 2')).toBeInTheDocument();
    expect(screen.getByText('¿Cuál es el antiarrítmico de elección en taquicardia supraventricular por reentrada nodal?')).toBeInTheDocument();
    expect(screen.getByText('Adenosina intravenosa')).toBeInTheDocument();
    expect(screen.getByText('Digoxina')).toBeInTheDocument();

    // Select option A
    const radioA = screen.getByRole('radio', { name: /a adenosina intravenosa/i });
    await user.click(radioA);
    expect(radioA).toBeChecked();

    // Click "Guardar respuesta"
    const saveBtn = screen.getByRole('button', { name: /guardar respuesta/i });
    await user.click(saveBtn);

    await waitFor(() => {
      expect(global.fetch).toHaveBeenCalledWith(
        expect.stringContaining('/api/mock-exam-attempts/25/answers'),
        expect.objectContaining({
          method: 'POST',
          body: JSON.stringify({ position: 1, letter: 'A' }),
        })
      );
      expect(screen.getByText(/respuesta guardada/i)).toBeInTheDocument();
    });
  });

  it('navigates to another question via question navigator', async () => {
    const user = userEvent.setup();
    mockAuth.mockResolvedValue({
      user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-1' },
    });

    (global.fetch as jest.Mock).mockResolvedValueOnce({
      ok: true,
      json: async () => MOCK_IN_PROGRESS_ATTEMPT,
    });

    const Component = await SimulacroAttemptPage({
      params: Promise.resolve({ id: '1', attemptId: '25' }),
      searchParams: Promise.resolve({ position: '1' }),
    });
    render(Component);

    // Click position button '2' in navigator
    const navButtons = screen.getAllByRole('button', { name: /^[12]$/ });
    await user.click(navButtons[1]); // Question 2

    expect(screen.getByText('Pregunta 2 de 2')).toBeInTheDocument();
    expect(screen.getByText('¿Qué célula produce surfactante pulmonar?')).toBeInTheDocument();
  });

  it('navigates between questions with ArrowLeft and ArrowRight keys matching Anterior and Siguiente buttons', async () => {
    const user = userEvent.setup();
    mockAuth.mockResolvedValue({
      user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-1' },
    });

    const attemptWithSavedAnswer = {
      ...MOCK_IN_PROGRESS_ATTEMPT,
      answeredCount: 1,
      items: [
        { ...MOCK_IN_PROGRESS_ATTEMPT.items[0], answered: true, selectedLetter: 'B' },
        MOCK_IN_PROGRESS_ATTEMPT.items[1],
      ],
    };

    (global.fetch as jest.Mock).mockResolvedValueOnce({
      ok: true,
      json: async () => attemptWithSavedAnswer,
    });

    const Component = await SimulacroAttemptPage({
      params: Promise.resolve({ id: '1', attemptId: '25' }),
      searchParams: Promise.resolve({ position: '1' }),
    });
    render(Component);

    expect(screen.getByText('Pregunta 1 de 2')).toBeInTheDocument();

    // ArrowLeft on first question does nothing (same as no Anterior button)
    await user.keyboard('{ArrowLeft}');
    expect(screen.getByText('Pregunta 1 de 2')).toBeInTheDocument();

    // ArrowRight advances to question 2 (same as Siguiente)
    await user.keyboard('{ArrowRight}');
    expect(screen.getByText('Pregunta 2 de 2')).toBeInTheDocument();
    expect(screen.getByText('¿Qué célula produce surfactante pulmonar?')).toBeInTheDocument();

    // ArrowRight on last question does nothing (same as no Siguiente button)
    await user.keyboard('{ArrowRight}');
    expect(screen.getByText('Pregunta 2 de 2')).toBeInTheDocument();

    // Even when a radio input has focus, ArrowLeft goes back to question 1 and restores its selectedLetter ('B')
    const radioQ2 = screen.getByRole('radio', { name: /a neumocito tipo ii/i });
    await user.click(radioQ2);
    await user.keyboard('{ArrowLeft}');
    expect(screen.getByText('Pregunta 1 de 2')).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: /b digoxina/i })).toBeChecked();

    // While upload modal is open, ArrowRight does not change question in the background
    await user.click(screen.getByRole('button', { name: /subir hoja de respuestas/i }));
    await user.keyboard('{ArrowRight}');
    expect(screen.getByText('Pregunta 1 de 2')).toBeInTheDocument();
  });

  it('selects options A, B, C, and D when pressing number keys 1, 2, 3, and 4', async () => {
    const user = userEvent.setup();
    mockAuth.mockResolvedValue({
      user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-1' },
    });

    const attemptWithFourOptions = {
      ...MOCK_IN_PROGRESS_ATTEMPT,
      items: [
        {
          ...MOCK_IN_PROGRESS_ATTEMPT.items[0],
          options: [
            { letter: 'A', text: 'Adenosina intravenosa' },
            { letter: 'B', text: 'Digoxina' },
            { letter: 'C', text: 'Amiodarona' },
            { letter: 'D', text: 'Lidocaína' },
          ],
        },
        MOCK_IN_PROGRESS_ATTEMPT.items[1], // Only has options A and B
      ],
    };

    (global.fetch as jest.Mock).mockResolvedValueOnce({
      ok: true,
      json: async () => attemptWithFourOptions,
    });

    const Component = await SimulacroAttemptPage({
      params: Promise.resolve({ id: '1', attemptId: '25' }),
      searchParams: Promise.resolve({ position: '1' }),
    });
    render(Component);

    const radioA = screen.getByRole('radio', { name: /a adenosina intravenosa/i });
    const radioB = screen.getByRole('radio', { name: /b digoxina/i });
    const radioC = screen.getByRole('radio', { name: /c amiodarona/i });
    const radioD = screen.getByRole('radio', { name: /d lidocaína/i });

    await user.keyboard('1');
    expect(radioA).toBeChecked();

    await user.keyboard('2');
    expect(radioB).toBeChecked();

    await user.keyboard('3');
    expect(radioC).toBeChecked();

    await user.keyboard('4');
    expect(radioD).toBeChecked();

    // Move to Question 2 (which only has A and B): pressing 2 selects B, pressing 4 is safely ignored
    await user.keyboard('{ArrowRight}');
    expect(screen.getByText('Pregunta 2 de 2')).toBeInTheDocument();

    const q2RadioB = screen.getByRole('radio', { name: /b macrófago alveolar/i });
    await user.keyboard('2');
    expect(q2RadioB).toBeChecked();

    await user.keyboard('4');
    expect(q2RadioB).toBeChecked();
  });

  it('submits and finishes the mock exam attempt', async () => {
    const user = userEvent.setup();
    mockAuth.mockResolvedValue({
      user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-1' },
    });

    (global.fetch as jest.Mock)
      .mockResolvedValueOnce({
        ok: true,
        json: async () => MOCK_IN_PROGRESS_ATTEMPT,
      })
      .mockResolvedValueOnce({
        ok: true,
        json: async () => MOCK_FINISHED_ATTEMPT,
      });

    const Component = await SimulacroAttemptPage({
      params: Promise.resolve({ id: '1', attemptId: '25' }),
      searchParams: Promise.resolve({ position: '1' }),
    });
    render(Component);

    const finishBtn = screen.getByRole('button', { name: /entregar simulacro/i });
    await user.click(finishBtn);

    await waitFor(() => {
      expect(global.fetch).toHaveBeenCalledWith(
        expect.stringContaining('/api/mock-exam-attempts/25/finish'),
        expect.objectContaining({ method: 'POST' })
      );
      expect(mockPush).toHaveBeenCalledWith('/simulacros/1/attempts/25/result');
    });
  });

  it('imports a scanned answer sheet into the current attempt leaving it open for review and submission', async () => {
    const user = userEvent.setup();
    mockAuth.mockResolvedValue({
      user: { name: 'user1', role: 'USER', roles: ['ROLE_USER'], accessToken: 'token-1' },
    });

    (rasterizeUploadedSheet as jest.Mock).mockResolvedValueOnce([
      { width: 100, height: 132, data: new Uint8ClampedArray(100 * 132 * 4) },
    ]);
    (scanOmrSheet as jest.Mock).mockReturnValueOnce({
      items: [
        { position: 1, status: 'ANSWERED', selectedLetter: 'B', candidateLetters: ['B'], scores: { A: 0.05, B: 0.7 } },
        { position: 2, status: 'ANSWERED', selectedLetter: 'A', candidateLetters: ['A'], scores: { A: 0.68, B: 0.06 } },
      ],
      answeredCount: 2,
      blankCount: 0,
      ambiguousCount: 0,
      rotationDegrees: 0,
      warpedImage: { width: 100, height: 132, data: new Uint8ClampedArray(100 * 132 * 4) },
    });

    (global.fetch as jest.Mock)
      .mockResolvedValueOnce({
        ok: true,
        json: async () => MOCK_IN_PROGRESS_ATTEMPT,
      })
      .mockResolvedValueOnce({
        ok: true,
        json: async () => ({
          ...MOCK_IN_PROGRESS_ATTEMPT,
          answeredCount: 2,
          items: [
            { ...MOCK_IN_PROGRESS_ATTEMPT.items[0], answered: true, selectedLetter: 'B' },
            { ...MOCK_IN_PROGRESS_ATTEMPT.items[1], answered: true, selectedLetter: 'A' },
          ],
        }),
      });

    const Component = await SimulacroAttemptPage({
      params: Promise.resolve({ id: '1', attemptId: '25' }),
      searchParams: Promise.resolve({ position: '1' }),
    });
    render(Component);

    await user.click(screen.getByRole('button', { name: /subir hoja de respuestas/i }));

    const fileInput = screen.getByLabelText(/seleccionar hoja de respuestas escaneada/i);
    const fakePdf = new File(['%PDF-1.4'], 'hoja.pdf', { type: 'application/pdf' });
    await user.upload(fileInput, fakePdf);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /rellenar simulacro/i })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /rellenar simulacro/i }));

    await waitFor(() => {
      expect(global.fetch).toHaveBeenCalledWith(
        expect.stringContaining('/api/mock-exam-attempts/25/answers/bulk'),
        expect.objectContaining({
          method: 'POST',
          body: JSON.stringify({
            answers: [
              { position: 1, letter: 'B' },
              { position: 2, letter: 'A' },
            ],
            replaceExisting: true,
          }),
        })
      );
      expect(screen.getByText('Respondidas: 2 / 2')).toBeInTheDocument();
      // Radio B for question 1 should now be checked and ready before user clicks Entregar simulacro
      const radioB = screen.getByRole('radio', { name: /b digoxina/i });
      expect(radioB).toBeChecked();
      expect(global.fetch).not.toHaveBeenCalledWith(
        expect.stringContaining('/finish'),
        expect.anything()
      );
    });
  });
});
