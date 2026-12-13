import { createPinia } from 'pinia'
import { createApp } from 'vue'

import App from './App.vue'
import './assets/main.css'
import { i18n } from './i18n'
import { createAppRouter } from './router'

const app = createApp(App)

// Pinia first: the router's sign-in guard reads the session from the first navigation on.
app.use(createPinia())
app.use(i18n)
app.use(createAppRouter())

app.mount('#app')
