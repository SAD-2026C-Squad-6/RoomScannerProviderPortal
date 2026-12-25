import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

import { setupMockApi } from '@/test/mockApi'

import { CheckEmail } from './CheckEmail'

setupMockApi()

describe('CheckEmail', () => {
  it('names the address and resends the link (PP-REG-S03)', async () => {
    render(
      <MemoryRouter>
        <CheckEmail email="hello@sunrise.vn" />
      </MemoryRouter>,
    )
    expect(screen.getByText('hello@sunrise.vn')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Go to sign in' })).toHaveAttribute('href', '/login')
    await userEvent.click(screen.getByRole('button', { name: 'Send the link again' }))
    expect(await screen.findByRole('button', { name: 'Link sent again' })).toBeDisabled()
  })

  it('still makes sense when opened without an address', () => {
    render(
      <MemoryRouter>
        <CheckEmail email={null} />
      </MemoryRouter>,
    )
    expect(screen.getByText(/the email you signed up with/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Send the link again' })).not.toBeInTheDocument()
  })
})
