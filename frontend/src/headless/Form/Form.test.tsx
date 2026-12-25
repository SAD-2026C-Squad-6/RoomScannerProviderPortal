import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { TextField } from '@/ui'

import { FormErrorSummary, useForm, type SubmitFailure } from '.'

interface Values {
  name: string
  guests: string
}

function RoomForm({ onSubmit, mapError }: { onSubmit: (values: Values) => Promise<void>; mapError?: (error: unknown) => SubmitFailure }) {
  const form = useForm<Values>({
    initialValues: { name: '', guests: '2' },
    validators: {
      name: (value) => (value.trim() ? null : 'Give the room a name.'),
      guests: (value) => (/^([1-9]|1\d|20)$/.test(value) ? null : 'A whole number, 1 to 20.'),
    },
    onSubmit,
    mapError,
  })
  return (
    <form noValidate onSubmit={form.handleSubmit}>
      <FormErrorSummary count={form.errorCount} goal="save this room" message={form.formError} />
      <TextField label="Room name" error={form.errors.name} {...form.input('name')} />
      <TextField label="Guests it sleeps" error={form.errors.guests} {...form.input('guests')} />
      <span>{form.dirty ? 'Unsaved changes' : 'Saved'}</span>
      <button type="submit" disabled={form.submitting}>
        Save
      </button>
    </form>
  )
}

describe('useForm', () => {
  it('hides errors until a field is left, then validates live', async () => {
    render(<RoomForm onSubmit={vi.fn()} />)
    const name = screen.getByLabelText('Room name')
    expect(screen.queryByText('Give the room a name.')).not.toBeInTheDocument()
    await userEvent.click(name)
    await userEvent.tab()
    expect(name).toHaveAccessibleDescription('Give the room a name.')
    await userEvent.type(name, 'Lake View')
    expect(name).not.toHaveAttribute('aria-invalid')
  })

  it('counts errors and focuses the first wrong field on submit', async () => {
    const onSubmit = vi.fn()
    render(<RoomForm onSubmit={onSubmit} />)
    await userEvent.clear(screen.getByLabelText('Guests it sleeps'))
    await userEvent.type(screen.getByLabelText('Guests it sleeps'), '0')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Fix 2 fields to save this room.')
    await waitFor(() => expect(screen.getByLabelText('Room name')).toHaveFocus())
    expect(onSubmit).not.toHaveBeenCalled()
  })

  it('submits valid values and tracks dirty state', async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined)
    render(<RoomForm onSubmit={onSubmit} />)
    expect(screen.getByText('Saved')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Room name'), 'Lake View')
    expect(screen.getByText('Unsaved changes')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(onSubmit).toHaveBeenCalledWith({ name: 'Lake View', guests: '2' })
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('shows server field errors until that field changes', async () => {
    const onSubmit = vi.fn().mockRejectedValue(new Error('400'))
    const mapError = () => ({ fields: { name: 'A room with this name already exists.' } })
    render(<RoomForm onSubmit={onSubmit} mapError={mapError} />)
    const name = screen.getByLabelText('Room name')
    await userEvent.type(name, 'Lake View')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('A room with this name already exists.')).toBeInTheDocument()
    expect(screen.getByRole('alert')).toHaveTextContent('Fix 1 field to save this room.')
    await userEvent.type(name, ' 2')
    expect(screen.queryByText('A room with this name already exists.')).not.toBeInTheDocument()
  })

  it('shows a form-level failure', async () => {
    render(<RoomForm onSubmit={vi.fn().mockRejectedValue(new Error('offline'))} />)
    await userEvent.type(screen.getByLabelText('Room name'), 'Lake View')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('That did not go through.')
  })

  it('disables a second submit while the first is pending', async () => {
    let finish: () => void = () => {}
    const onSubmit = vi.fn(() => new Promise<void>((resolve) => (finish = resolve)))
    render(<RoomForm onSubmit={onSubmit} />)
    await userEvent.type(screen.getByLabelText('Room name'), 'Lake View')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled()
    finish()
    await waitFor(() => expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled())
    expect(onSubmit).toHaveBeenCalledTimes(1)
  })
})
