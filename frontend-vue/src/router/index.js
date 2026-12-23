import { createRouter, createWebHistory } from 'vue-router'
import Login from '../views/Login.vue'
import Register from '../views/Register.vue'
import Layout from '../views/Layout.vue'
import Home from '../views/Home.vue'
import WorkoutList from '../views/WorkoutList.vue'
import WorkoutDetail from '../views/WorkoutDetail.vue'
import Exercises from '../views/Exercises.vue'
import Plans from '../views/Plans.vue'
import Diet from '../views/Diet.vue'
import Metrics from '../views/Metrics.vue'
import Stats from '../views/Stats.vue'
import Coach from '../views/Coach.vue'
import NotFound from '../views/NotFound.vue'

const routes = [
  { path: '/login', component: Login },
  { path: '/register', component: Register },
  {
    path: '/',
    component: Layout,
    meta: { requiresAuth: true },
    redirect: '/dashboard',
    children: [
      { path: 'dashboard', component: Home },
      { path: 'workouts', component: WorkoutList },
      { path: 'workouts/:id', component: WorkoutDetail },
      { path: 'exercises', component: Exercises },
      { path: 'plans', component: Plans },
      { path: 'diet', component: Diet },
      { path: 'metrics', component: Metrics },
      { path: 'stats', component: Stats },
      { path: 'coach', component: Coach },
    ],
  },
  { path: '/:pathMatch(.*)*', component: NotFound },
]

const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach((to) => {
  if (to.meta.requiresAuth && !localStorage.getItem('token')) return '/login'
  return true
})

export default router
