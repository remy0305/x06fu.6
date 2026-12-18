import { requireOptionalNativeModule, type EventSubscription } from 'expo-modules-core';
import type { Goal } from './domain';
import { validateGoal } from './domain';

type TrainingModule = {
  initialize(): Promise<{ databaseDirectory: string; videoDirectory: string }>;
  startTraining(player: number, shots: number, made: number, seconds: number, all: boolean, court: boolean): Promise<void>;
  addListener(event: 'onTrainingReturn', callback: () => void): EventSubscription;
};
export const trainingModule = requireOptionalNativeModule<TrainingModule>('SwishTraining');
export async function startTraining(player: number, goal: Goal, court: boolean) {
  validateGoal(goal);
  if (!trainingModule) throw Error('此版本尚未接好 iOS 本機 AI 訓練。Android 請使用 Expo 開發版。');
  await trainingModule.startTraining(player, goal.shots, goal.made, goal.seconds, goal.all, court);
}
