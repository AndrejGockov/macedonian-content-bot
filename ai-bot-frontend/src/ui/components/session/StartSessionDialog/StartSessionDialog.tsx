import { useState } from 'react';
import {
    Button, Dialog, DialogActions, DialogContent, DialogTitle, Grid, IconButton, MenuItem,
    TextField
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/Delete';
import AddIcon from '@mui/icons-material/Add';
import useSessions from '../../../../hooks/useSessions.ts';
import type { CreateTargetRequest, TargetType } from '../../../../api/types/session.ts';

interface StartSessionDialogProps {
    open: boolean;
    onClose: () => void;
}

const targetTypes: TargetType[] = ['PROFILE', 'HASHTAG', 'KEYWORD', 'FEED_URL'];

const StartSessionDialog = ({ open, onClose }: StartSessionDialogProps) => {
    const { onCreate } = useSessions();

    const [description, setDescription] = useState('');
    const [targets, setTargets] = useState<CreateTargetRequest[]>([{ type: 'PROFILE', value: '' }]);

    const updateTarget = (index: number, patch: Partial<CreateTargetRequest>) => {
        setTargets((prev) => prev.map((t, i) => (i === index ? { ...t, ...patch } : t)));
    };

    const addTarget = () => setTargets((prev) => [...prev, { type: 'PROFILE', value: '' }]);
    const removeTarget = (index: number) => setTargets((prev) => prev.filter((_, i) => i !== index));

    const handleSubmit = async () => {
        await onCreate({
            socialNetwork: 'REDDIT',
            description,
            targets: targets.filter((t) => t.value.trim() !== '')
        });
        setDescription('');
        setTargets([{ type: 'PROFILE', value: '' }]);
        onClose();
    };

    return (
        <Dialog open={open} onClose={onClose} fullWidth maxWidth='sm'>
            <DialogTitle>New Extraction Session (Reddit)</DialogTitle>
            <DialogContent>
                <TextField
                    fullWidth
                    label='Description'
                    margin='normal'
                    value={description}
                    onChange={(e) => setDescription(e.target.value)}
                />
                {targets.map((target, index) => (
                    <Grid container spacing={1} alignItems='center' key={index} sx={{ mt: 1 }}>
                        <Grid size={4}>
                            <TextField
                                select
                                fullWidth
                                label='Type'
                                value={target.type}
                                onChange={(e) => updateTarget(index, { type: e.target.value as TargetType })}
                            >
                                {targetTypes.map((type) => (
                                    <MenuItem key={type} value={type}>{type}</MenuItem>
                                ))}
                            </TextField>
                        </Grid>
                        <Grid size={7}>
                            <TextField
                                fullWidth
                                label='Value'
                                placeholder={
                                    target.type === 'PROFILE'
                                        ? 'u/username'
                                        : target.type === 'FEED_URL'
                                            ? 'https://old.reddit.com/r/...'
                                            : 'search term'
                                }
                                value={target.value}
                                onChange={(e) => updateTarget(index, { value: e.target.value })}
                            />
                        </Grid>
                        <Grid size={1}>
                            <IconButton onClick={() => removeTarget(index)} disabled={targets.length === 1}>
                                <DeleteIcon/>
                            </IconButton>
                        </Grid>
                    </Grid>
                ))}
                <Button startIcon={<AddIcon/>} onClick={addTarget} sx={{ mt: 1 }}>
                    Add target
                </Button>
            </DialogContent>
            <DialogActions>
                <Button onClick={onClose}>Cancel</Button>
                <Button variant='contained' onClick={handleSubmit}>Create</Button>
            </DialogActions>
        </Dialog>
    );
};

export default StartSessionDialog;