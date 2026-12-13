import { AppRoutes } from '@/app/routes'
import { LanguageProvider } from '@/i18n'

function App() {
  return (
    <LanguageProvider>
      <AppRoutes />
    </LanguageProvider>
  )
}

export default App
