import type { PropsWithChildren } from 'react';
import { Pressable, StyleSheet, Switch, Text, TextInput, View, type TextInputProps } from 'react-native';
export const colors = { ocean: '#3071BF', ink: '#213D58', cream: '#FFF9EC', blue: '#E3F0FF', orange: '#FFB35B' };
export function Button({ children, onPress, primary = false, disabled = false }: PropsWithChildren<{onPress: () => void; primary?: boolean; disabled?: boolean}>) {
  return <Pressable accessibilityRole="button" disabled={disabled} onPress={onPress}
    style={({pressed}) => [styles.button, primary && {backgroundColor: colors.orange}, (pressed || disabled) && {opacity: .55}]}>
    <Text style={styles.buttonText}>{children}</Text></Pressable>;
}
export function Card({children}: PropsWithChildren) { return <View style={styles.card}>{children}</View>; }
export function Heading({children}: PropsWithChildren) { return <Text style={styles.heading}>{children}</Text>; }
export function Copy({children}: PropsWithChildren) { return <Text style={styles.copy}>{children}</Text>; }
export function SwitchRow({label, value, onChange}: {label: string; value: boolean; onChange: (v: boolean) => void}) {
  return <View style={styles.switchRow}><Text style={[styles.copy, {flex: 1}]}>{label}</Text>
    <Switch accessibilityLabel={label} value={value} onValueChange={onChange} trackColor={{true: colors.ocean}}/></View>;
}
export function Field({label, ...props}: TextInputProps & {label: string}) {
  return <View style={{marginVertical: 7}}><Text style={styles.label}>{label}</Text>
    <TextInput {...props} accessibilityLabel={label} placeholderTextColor="#677C92" style={[styles.input, props.multiline && {minHeight: 96, textAlignVertical: 'top'}]}/></View>;
}
export const styles = StyleSheet.create({
  root: {flex: 1, backgroundColor: colors.ocean},
  content: {padding: 20, gap: 16, paddingBottom: 40, width: '100%', maxWidth: 660, alignSelf: 'center'},
  card: {backgroundColor: colors.cream, borderRadius: 24, padding: 20, gap: 8},
  heading: {fontSize: 26, lineHeight: 36, fontWeight: '700', color: colors.ink},
  copy: {fontSize: 16, lineHeight: 25, color: colors.ink},
  label: {fontSize: 15, color: colors.ink, marginBottom: 6},
  input: {minHeight: 50, padding: 12, borderRadius: 14, borderWidth: 1, borderColor: '#A4BED7', backgroundColor: 'white', fontSize: 17, color: colors.ink},
  button: {backgroundColor: colors.blue, borderRadius: 16, minHeight: 52, justifyContent: 'center', padding: 14, marginVertical: 3},
  buttonText: {fontSize: 17, color: colors.ink, textAlign: 'center', fontWeight: '600'},
  title: {fontSize: 30, fontWeight: '700', color: 'white', lineHeight: 42},
  eyebrow: {color: '#E1F0FF', fontSize: 13, letterSpacing: 3},
  hero: {width: '100%', height: 210, borderRadius: 26, backgroundColor: '#4D97DE'},
  switchRow: {flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: 12, marginVertical: 8},
});
