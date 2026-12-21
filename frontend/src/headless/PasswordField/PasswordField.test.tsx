import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'

import { passwordChecks } from '@/utils/validation'

import { PasswordField } from '.'

function SignUpPassword({ error }: { error?: string }) {
  const [value, setValue] = useState('')
  const [visible, setVisible] = useState(false)
  return (
    <>
      <PasswordField
        label="Password"
        value={value}
        onChange={(event) => setValue(event.target.value)}
        error={error}
        rules={passwordChecks(value)}
        visible={visible}
        onVisibleChange={setVisible}
      />
      <PasswordField label="Repeat password" value="" onChange={() => {}} visible={visible} hideToggle />
    </>
  )
}

describe('PasswordField', () => {
  it('shows and hides the password, for both fields together', async () => {
    render(<SignUpPassword />)
    const password = screen.getByLabelText('Password')
    expect(password).toHaveAttribute('type', 'password')
    expect(screen.getByLabelText('Repeat password')).toHaveAttribute('type', 'password')
    await userEvent.click(screen.getByRole('button', { name: 'Show password' }))
    expect(password).toHaveAttribute('type', 'text')
    expect(screen.getByLabelText('Repeat password')).toHaveAttribute('type', 'text')
    expect(screen.getByRole('button', { name: 'Show password' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getAllByRole('button')).toHaveLength(1)
  })

  it('ticks rules as they are met and links them after the error', async () => {
    render(<SignUpPassword error="The password needs every rule below." />)
    const password = screen.getByLabelText('Password')
    await userEvent.type(password, 'Abcdefgh')
    const rules = screen.getByRole('list', { name: 'Password rules' })
    expect(rules).toHaveTextContent('At least 8 characters, done')
    expect(rules).toHaveTextContent('One number, not yet')
    expect(password.getAttribute('aria-describedby')?.split(' ')).toEqual([expect.stringMatching(/-error$/), rules.id])
  })

  it('works uncontrolled without rules', async () => {
    render(<PasswordField label="Password" autoComplete="current-password" />)
    await userEvent.click(screen.getByRole('button', { name: 'Show password' }))
    expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'text')
    expect(screen.queryByRole('list')).not.toBeInTheDocument()
  })
})
